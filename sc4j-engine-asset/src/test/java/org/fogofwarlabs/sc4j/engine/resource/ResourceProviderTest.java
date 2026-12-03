package org.fogofwarlabs.sc4j.engine.resource;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;

/**
 * Tests the default check of a provider for a resource: it loads the resource and tells a missing resource from one that cannot be read.
 */
final class ResourceProviderTest {
    private static final @NotNull ResourceKey PRESENT = ResourceKey.of("present");
    private static final @NotNull ResourceKey BROKEN = ResourceKey.of("broken");

    /**
     * Has one file and one file that cannot be read.
     */
    private static final class OneFileProvider implements ResourceProvider {
        @Override
        public <T> @NotNull T load(@NotNull ResourceType<T> type, @NotNull ResourceKey key) throws IOException {
            if (type == ResourceTypes.FILE && key.equals(BROKEN)) {
                throw Exceptions.newIOException("The file {0} cannot be read.", key);
            }

            if (type != ResourceTypes.FILE || !key.equals(PRESENT)) {
                throw ResourceNotFoundException.create(type, key);
            }

            return type.cast(new RawFile(key.toString(), new byte[0]));
        }
    }

    @Test
    void contains_should_tell_a_missing_resource_from_one_that_cannot_be_read() throws IOException {
        ResourceProvider provider = new OneFileProvider();

        Assertions.assertTrue(provider.contains(ResourceTypes.FILE, PRESENT));
        Assertions.assertFalse(provider.contains(ResourceTypes.FILE, ResourceKey.of("missing")));
        Assertions.assertFalse(provider.contains(ResourceTypes.SOUND, PRESENT), "a type the provider does not offer");
        Assertions.assertThrows(IOException.class, () -> provider.contains(ResourceTypes.FILE, BROKEN));
    }
}
