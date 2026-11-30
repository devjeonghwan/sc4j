/**
 * Defines the content identities, their {@link org.fogofwarlabs.sc4j.engine.content.type.ContentId} and the registries that own their
 * indices.
 * <p>
 * An identity ({@link org.fogofwarlabs.sc4j.engine.content.type.UnitType}, the faction, resource kind, damage kind, stat, animation kind and the
 * other final subclasses of {@link org.fogofwarlabs.sc4j.engine.content.type.ContentType}) holds no values: it is a constant or a loaded
 * element a mod refers to in source, named by its content id in data files, maps, saves and diagnostics. A
 * {@link org.fogofwarlabs.sc4j.engine.content.type.TypeRegistry} gives each identity the index of its registration position and freezes it
 * with the registry; the index belongs to the registry, so one identity may have different indices in different registries. A
 * {@link org.fogofwarlabs.sc4j.engine.content.type.DefinitionRegistry} also keeps the definition at that index, and a
 * {@link org.fogofwarlabs.sc4j.engine.content.type.TypeResolver} finds the registry of an identity class in a frozen content. A mod may
 * define its own identity kinds by extending {@code ContentType}.
 */
package org.fogofwarlabs.sc4j.engine.content.type;
