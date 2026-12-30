package org.glstudio.nexus.utils;

import org.bukkit.Bukkit;
import org.bukkit.Chunk;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.world.ChunkUnloadEvent;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;

import java.time.Duration;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.OptionalLong;
import java.util.UUID;

/**
 * Remembers when something happened to single blocks, such as "a player placed this block", for a while.
 * The marks live in each chunk's persistent data under {@code <plugin>:<key>}, so they survive restarts and
 * go away with the chunk; chunks in use are kept in memory and written back when they unload and every
 * 30 seconds. A chunk keeps at most {@value #MAX_ENTRIES} marks, the oldest go first.
 *
 * <p>Typical use, so breaking a block a player placed does not count:
 * <pre>{@code
 * BlockMarks placed = new BlockMarks(plugin, tasks, "placed", Duration.ofDays(14));
 * placed.start();
 * // BlockPlaceEvent:  placed.mark(block);
 * // BlockBreakEvent:  if (placed.has(block)) return; ...; placed.forget(block);
 * // onDisable:        placed.stop();
 * }</pre>
 *
 * <p>Every method is for the main thread.
 */
public final class BlockMarks implements Listener {

    /** Most marks kept per chunk. */
    public static final int MAX_ENTRIES = 4096;

    private static final long FLUSH_TICKS = 20L * 30;

    private final JavaPlugin plugin;
    private final Tasks tasks;
    private final NamespacedKey key;
    private final Map<ChunkId, ChunkData> chunks = new HashMap<>();
    private long keepMillis;
    private BukkitTask flusher;

    /**
     * Creates the marks; nothing is remembered until {@link #start()}.
     *
     * @param plugin the plugin, whose name is the namespace of the data key
     * @param tasks  the plugin's tasks
     * @param key    the data key, such as {@code placed}
     * @param keep   how long a mark lasts; zero or negative turns the marks off
     */
    public BlockMarks(JavaPlugin plugin, Tasks tasks, String key, Duration keep) {
        this.plugin = plugin;
        this.tasks = tasks;
        this.key = new NamespacedKey(plugin, key);
        setKeep(keep);
    }

    /**
     * Changes how long a mark lasts, for example after a reload.
     *
     * @param keep how long; zero or negative turns the marks off
     */
    public void setKeep(Duration keep) {
        this.keepMillis = keep == null || keep.isNegative() ? 0 : keep.toMillis();
    }

    /**
     * Returns whether the marks are on.
     *
     * @return {@code true} if a mark lasts longer than zero
     */
    public boolean isEnabled() {
        return keepMillis > 0;
    }

    /**
     * Starts writing changed chunks every 30 seconds and when they unload. Calling it twice does nothing.
     */
    public void start() {
        if (flusher != null) return;
        Bukkit.getPluginManager().registerEvents(this, plugin);
        flusher = tasks.timer(FLUSH_TICKS, FLUSH_TICKS, this::flushAll);
    }

    /**
     * Writes every changed chunk and forgets them all. Call it when the plugin stops.
     */
    public void stop() {
        if (flusher != null) {
            flusher.cancel();
            flusher = null;
        }
        HandlerList.unregisterAll(this);
        flushAll();
        chunks.clear();
    }

    /**
     * Returns whether a block has a mark that has not run out.
     *
     * @param block the block
     * @return {@code true} if marked
     */
    public boolean has(Block block) {
        return at(block).isPresent();
    }

    /**
     * Returns when a block was marked, if the mark has not run out.
     *
     * @param block the block
     * @return epoch milliseconds, or empty
     */
    public OptionalLong at(Block block) {
        if (!isEnabled()) return OptionalLong.empty();
        Long at = data(block).marks.get(pack(block.getX(), block.getY(), block.getZ()));
        return at != null && System.currentTimeMillis() - at < keepMillis ? OptionalLong.of(at) : OptionalLong.empty();
    }

    /**
     * Marks a block now.
     *
     * @param block the block
     */
    public void mark(Block block) {
        mark(block, System.currentTimeMillis());
    }

    /**
     * Marks a block at a given time.
     *
     * @param block the block
     * @param at    epoch milliseconds
     */
    public void mark(Block block, long at) {
        if (!isEnabled()) return;
        ChunkData data = data(block);
        data.marks.put(pack(block.getX(), block.getY(), block.getZ()), at);
        data.dirty = true;
    }

    /**
     * Removes the mark of a block, for example once it is broken.
     *
     * @param block the block
     */
    public void forget(Block block) {
        if (!isEnabled()) return;
        ChunkData data = data(block);
        if (data.marks.remove(pack(block.getX(), block.getY(), block.getZ())) != null) data.dirty = true;
    }

    /**
     * Writes a chunk's marks and forgets them when it unloads.
     *
     * @param event the unload
     */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onUnload(ChunkUnloadEvent event) {
        Chunk chunk = event.getChunk();
        ChunkData data = chunks.remove(new ChunkId(chunk.getWorld().getUID(), chunk.getX(), chunk.getZ()));
        if (data != null && data.dirty) write(chunk, data);
    }

    private void flushAll() {
        Iterator<Map.Entry<ChunkId, ChunkData>> iterator = chunks.entrySet().iterator();
        while (iterator.hasNext()) {
            Map.Entry<ChunkId, ChunkData> entry = iterator.next();
            ChunkId id = entry.getKey();
            World world = Bukkit.getWorld(id.world());
            if (world == null || !world.isChunkLoaded(id.x(), id.z())) {
                iterator.remove();
                continue;
            }
            if (entry.getValue().dirty) write(world.getChunkAt(id.x(), id.z()), entry.getValue());
        }
    }

    private ChunkData data(Block block) {
        int chunkX = block.getX() >> 4;
        int chunkZ = block.getZ() >> 4;
        ChunkId id = new ChunkId(block.getWorld().getUID(), chunkX, chunkZ);
        ChunkData data = chunks.get(id);
        if (data == null) {
            data = new ChunkData();
            decode(block.getChunk().getPersistentDataContainer().get(key, PersistentDataType.LONG_ARRAY), data.marks);
            chunks.put(id, data);
        }
        return data;
    }

    private void write(Chunk chunk, ChunkData data) {
        PersistentDataContainer container = chunk.getPersistentDataContainer();
        long[] values = encode(data.marks, System.currentTimeMillis(), keepMillis, MAX_ENTRIES);
        if (values.length == 0) {
            container.remove(key);
        } else {
            container.set(key, PersistentDataType.LONG_ARRAY, values);
        }
        data.dirty = false;
    }

    /**
     * Packs a block's position inside its chunk: 4 bits x, 4 bits z, the rest the height.
     *
     * @param x the block's x
     * @param y the block's y
     * @param z the block's z
     * @return the packed position
     */
    static int pack(int x, int y, int z) {
        return ((y + 4096) << 8) | ((x & 15) << 4) | (z & 15);
    }

    /**
     * Reads stored marks: pairs of packed position and time.
     *
     * @param stored the stored values, or {@code null}
     * @param into   where to put them
     */
    static void decode(long[] stored, Map<Integer, Long> into) {
        if (stored == null) return;
        for (int i = 0; i + 1 < stored.length; i += 2) into.put((int) stored[i], stored[i + 1]);
    }

    /**
     * Drops the marks that ran out and the oldest beyond {@code max}, and returns the rest as stored pairs.
     *
     * @param marks      the marks, changed in place
     * @param now        epoch milliseconds
     * @param keepMillis how long a mark lasts
     * @param max        most marks kept
     * @return pairs of packed position and time, empty when none are left
     */
    static long[] encode(Map<Integer, Long> marks, long now, long keepMillis, int max) {
        marks.values().removeIf(at -> keepMillis <= 0 || now - at >= keepMillis);
        if (marks.size() > max) {
            marks.entrySet().stream()
                    .sorted(Map.Entry.comparingByValue())
                    .limit(marks.size() - max)
                    .map(Map.Entry::getKey)
                    .toList()
                    .forEach(marks::remove);
        }
        long[] values = new long[marks.size() * 2];
        int i = 0;
        for (Map.Entry<Integer, Long> entry : marks.entrySet()) {
            values[i++] = entry.getKey();
            values[i++] = entry.getValue();
        }
        return values;
    }

    private record ChunkId(UUID world, int x, int z) {
    }

    private static final class ChunkData {
        private final Map<Integer, Long> marks = new HashMap<>();
        private boolean dirty;
    }
}
