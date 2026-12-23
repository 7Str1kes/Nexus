package org.glstudio.nexus.network;

import org.glstudio.nexus.utils.Diagnostics;
import org.glstudio.nexus.utils.LoggerUtils;

import java.util.Objects;
import java.util.function.Consumer;

/**
 * The Redis link of a plugin in one object: the connection ({@link RedisConnector}), its pub/sub channel
 * ({@link PacketChannel}) and the signed packets on it ({@link PacketCodec}). It is what each plugin's
 * {@code RedisService} used to do by hand: connect refusing insecure settings, decode and verify what
 * arrives, hand it to the plugin, and sign what it publishes. A forged or unreadable message is logged
 * and dropped; it never reaches the handler.
 *
 * <pre>{@code
 * PacketBus<Packet> bus = new PacketBus<>(settings, 8, "GL-Coinflip",
 *         new PacketCodec<>(new Gson(), PacketType::classOf));
 * bus.connect("fabricate coinflip results");          // blocking: run it on the IO executor
 * bus.subscribe(packetHandler::handle);               // called on the receiver thread
 * bus.publish(new GameStartedPacket(...));            // blocking
 * bus.close();                                        // on shutdown
 * }</pre>
 *
 * @param <P> the plugin's packet type
 */
public final class PacketBus<P extends NetworkPacket> {

    private final NetworkSettings settings;
    private final RedisConnector connector;
    private final PacketChannel channel;
    private final PacketCodec<P> codec;
    private final String name;

    /**
     * Creates the bus; nothing connects until {@link #connect(String)}.
     *
     * @param settings       the multi-server settings: Redis, channel and secret
     * @param maxConnections the most Redis connections in the pool
     * @param name           the plugin's name, for the receiver threads and the logs
     * @param codec          reads and writes the plugin's packets
     */
    public PacketBus(NetworkSettings settings, int maxConnections, String name, PacketCodec<P> codec) {
        this.settings = Objects.requireNonNull(settings, "settings");
        this.name = Objects.requireNonNull(name, "name");
        this.codec = Objects.requireNonNull(codec, "codec");
        this.connector = new RedisConnector(settings, maxConnections);
        this.channel = new PacketChannel(connector, settings.channel(), name);
    }

    /**
     * Connects, refusing a Redis without password and a weak secret unless {@code allow-insecure} is
     * on. Blocking.
     *
     * @param secretUse what a forged packet could do, for the error message, such as {@code "move players"}
     * @throws IllegalStateException if the settings are insecure
     * @throws RuntimeException      if Redis cannot be reached
     */
    public void connect(String secretUse) {
        connector.connect(secretUse);
    }

    /**
     * Connects like {@link #connect(String)}, accepting a weak secret with a warning when
     * {@code requireSecret} is {@code false}; only for plugins whose releases already allowed it.
     *
     * @param secretUse     what a forged packet could do
     * @param requireSecret {@code false} to warn about a weak secret instead of refusing it
     * @throws IllegalStateException if the settings are refused
     * @throws RuntimeException      if Redis cannot be reached
     */
    public void connect(String secretUse, boolean requireSecret) {
        connector.connect(secretUse, requireSecret);
    }

    /**
     * Starts listening on the channel. Does nothing while not connected. The handler runs on the
     * receiver thread, never on the main thread; an exception it throws is logged.
     *
     * @param handler gets every packet that decodes and whose signature is valid
     */
    public void subscribe(Consumer<P> handler) {
        Objects.requireNonNull(handler, "handler");
        if (!connector.isConnected()) return;
        channel.subscribe(message -> {
            P packet;
            try {
                packet = codec.decode(message, settings.secret());
            } catch (SecurityException e) {
                LoggerUtils.logWarn("Rejected a message on " + settings.channel() + ": " + e.getMessage());
                return;
            } catch (RuntimeException e) {
                Diagnostics.logFailure(name + " PacketBus#decode(" + settings.channel() + ")", e);
                return;
            }
            try {
                handler.accept(packet);
            } catch (RuntimeException e) {
                Diagnostics.logFailure(name + " PacketBus#handle(" + packet.type() + ")", e);
            }
        });
    }

    /**
     * Signs and publishes a packet to every server on the channel. Blocking.
     *
     * @param packet the packet
     * @return how many servers were listening
     * @throws RuntimeException if Redis cannot be reached
     */
    public long publish(P packet) {
        long receivers = channel.publish(codec.encode(packet, settings.secret()));
        if (receivers == 0) {
            LoggerUtils.logDebug(name, "No server is subscribed to " + settings.channel() + "; nobody else received "
                    + packet.type() + ".");
        }
        return receivers;
    }

    /**
     * Returns whether the connection is open.
     *
     * @return {@code true} between a successful connect and {@link #close()}
     */
    public boolean isConnected() {
        return connector.isConnected();
    }

    /**
     * Returns the settings.
     *
     * @return the settings
     */
    public NetworkSettings settings() {
        return settings;
    }

    /**
     * Returns the connection, for keys and sets next to the packets.
     *
     * @return the connector
     */
    public RedisConnector connector() {
        return connector;
    }

    /**
     * Returns the channel, for per-server streams.
     *
     * @return the channel
     */
    public PacketChannel channel() {
        return channel;
    }

    /**
     * Returns the codec.
     *
     * @return the codec
     */
    public PacketCodec<P> codec() {
        return codec;
    }

    /**
     * Stops listening and closes the connection pool.
     */
    public void close() {
        channel.close();
        connector.close();
    }
}
