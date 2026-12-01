/**
 * Defines the property families of the content schema: one declaration per field of a kind, with its name in data files, its default, its
 * column in the per-game table and its JSON codec.
 * <p>
 * {@link org.fogofwarlabs.sc4j.engine.content.property.TypeProperty} is the base of every family: {@code int}, {@code boolean}, a reference
 * to a type of another kind, a cost per resource kind, a tag set, a reference per enum key and a constant list of references. The engine
 * declares its own fields with them, and a mod declares its fields for any kind the same way; a mod may also add a family of its own by
 * extending {@code TypeProperty}.
 */
package org.fogofwarlabs.sc4j.engine.content.property;
