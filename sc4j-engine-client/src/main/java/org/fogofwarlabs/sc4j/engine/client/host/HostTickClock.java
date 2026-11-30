package org.fogofwarlabs.sc4j.engine.client.host;

/**
 * Reads the host's millisecond tick counter: the operating system's uptime clock that the platform's own display and input scheduling use. The
 * value is 32 bits wide and wraps, so only unsigned differences of two readings are meaningful.
 * <p>
 * The client platform chooses it ({@link org.fogofwarlabs.sc4j.engine.client.platform.ClientPlatform#getTickClock}): the operating system's
 * tick count where the platform reads one, a {@link MonotonicHostTickClock} otherwise.
 */
public interface HostTickClock {
    /**
     * Reads the tick counter.
     *
     * @return the milliseconds counter, wrapping at {@code 2^32}
     * @throws IllegalStateException if the platform call fails
     */
    int readTicks();
}
