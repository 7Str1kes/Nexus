package org.glstudio.nexus.hooks.mythicmobs;

import org.bukkit.Bukkit;
import org.bukkit.entity.Entity;
import org.jetbrains.annotations.Nullable;

import java.lang.reflect.Method;
import java.util.Optional;
import java.util.UUID;

/**
 * Questions to MythicMobs 5, safe to ask whether or not it is installed. MythicMobs is reached by reflection,
 * so a plugin neither needs it to compile nor to run: without it, or if its API changed, every answer is
 * "not a MythicMobs mob". The lookup is done once, the first time it is needed; call {@link #reset()} if
 * MythicMobs is enabled later (for example by a plugin manager).
 *
 * <p>Ask while the mob still exists: in {@code EntityDeathEvent} MythicMobs still knows it.
 */
public final class MythicMobsHook {

    private static final String PLUGIN = "MythicMobs";

    private static volatile @Nullable Lookup lookup;
    private static volatile boolean tried;

    private MythicMobsHook() {
    }

    /**
     * Returns whether MythicMobs is running.
     *
     * @return {@code true} if it is enabled
     */
    public static boolean isPresent() {
        try {
            return Bukkit.getPluginManager().isPluginEnabled(PLUGIN);
        } catch (Throwable noServer) {
            return false;
        }
    }

    /**
     * Returns whether MythicMobs is running and its API could be reached.
     *
     * @return {@code true} if {@link #mobType(Entity)} can answer
     */
    public static boolean isAvailable() {
        return lookup() != null;
    }

    /**
     * Returns the internal name of a MythicMobs mob, as written in its MythicMobs file (such as {@code SkeletalKnight}).
     *
     * @param entity the creature
     * @return the name, or empty when it is not a MythicMobs mob or MythicMobs is missing
     */
    public static Optional<String> mobType(Entity entity) {
        Lookup found = lookup();
        if (found == null) return Optional.empty();
        try {
            Object active = found.getActiveMob.invoke(found.mobManager, entity.getUniqueId());
            if (!(active instanceof Optional<?> optional) || optional.isEmpty()) return Optional.empty();
            Object type = found.getMobType.invoke(optional.get());
            return type == null ? Optional.empty() : Optional.of(type.toString());
        } catch (ReflectiveOperationException | RuntimeException e) {
            return Optional.empty();
        }
    }

    /**
     * Returns whether a creature is a MythicMobs mob.
     *
     * @param entity the creature
     * @return {@code true} if MythicMobs manages it
     */
    public static boolean isMythicMob(Entity entity) {
        return mobType(entity).isPresent();
    }

    /**
     * Forgets the lookup, so the next question looks MythicMobs up again.
     */
    public static void reset() {
        lookup = null;
        tried = false;
    }

    private static @Nullable Lookup lookup() {
        if (tried) return lookup;
        synchronized (MythicMobsHook.class) {
            if (tried) return lookup;
            if (isPresent()) {
                try {
                    Class<?> api = Class.forName("io.lumine.mythic.bukkit.MythicBukkit");
                    Object instance = api.getMethod("inst").invoke(null);
                    Object manager = api.getMethod("getMobManager").invoke(instance);
                    Method active = manager.getClass().getMethod("getActiveMob", UUID.class);
                    Method type = Class.forName("io.lumine.mythic.core.mobs.ActiveMob").getMethod("getMobType");
                    lookup = new Lookup(manager, active, type);
                } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
                    lookup = null;
                }
            }
            tried = true;
            return lookup;
        }
    }

    private record Lookup(Object mobManager, Method getActiveMob, Method getMobType) {
    }
}
