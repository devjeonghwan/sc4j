package org.fogofwarlabs.sc4j.engine.content.type;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Resolves the identities of a frozen content by kind: the registry of each identity class, which owns the indices that state snapshots,
 * commands and per-game tables store. A frozen content definition is one; a state snapshot reads and writes its type references through it.
 */
public interface TypeResolver {
    /**
     * Returns the registry of an identity class.
     *
     * @param <T>       the identity type
     * @param typeClass the identity class, such as {@code UnitType.class}
     * @return the registry
     * @throws IllegalArgumentException if the content has no registry of the class
     */
    <T extends ContentType> @NotNull TypeRegistry<T> getTypes(@NotNull Class<T> typeClass);


    /**
     * Returns the index of an optional identity in the registry of its class.
     *
     * @param type the identity, or {@code null} for none
     * @return the index, or {@link TypeRegistry#NO_INDEX} if the identity is {@code null}
     * @throws IllegalArgumentException if the content has no registry of the identity's class or the identity is not registered in it
     */
    default int requireIndex(@Nullable ContentType type) {
        if (type == null) {
            return TypeRegistry.NO_INDEX;
        }

        int index = this.getTypes(type.getClass()).indexOf(type);

        if (index == TypeRegistry.NO_INDEX) {
            throw Exceptions.newIllegalArgumentException("The type {0} is not registered.", type);
        }

        return index;
    }
}
