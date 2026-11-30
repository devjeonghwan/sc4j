package org.fogofwarlabs.sc4j.engine.pack;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.json.JsonObjectReader;
import org.fogofwarlabs.sc4j.engine.animation.*;
import org.fogofwarlabs.sc4j.engine.content.type.AnimationKind;
import org.fogofwarlabs.sc4j.engine.content.type.ContentId;
import org.fogofwarlabs.sc4j.engine.content.type.ImageType;
import org.fogofwarlabs.sc4j.engine.content.type.SoundType;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Reads the JSON animations of every sprite sheet of a pack into one {@link AnimationLibrary}.
 * <p>
 * Every sprite sheet is one animation set, named by the sheet id in the pack's namespace. A sheet with animations is also one program of
 * the same id: its animations in file order, each a label at its first instruction. An animation whose name is the name of a kind of the
 * pack is that kind's animation of the set; others are blocks to jump to or call. An object {@code {"label": name}}
 * in an animation labels the next instruction and is no instruction itself. Labels are resolved in a first pass, so
 * an instruction may name a label that comes later.
 */
final class PackAnimationReader {
    /**
     * The field of the animations of a sprite sheet definition.
     */
    static final @NotNull String ANIMATIONS_FIELD = "animations";
    /**
     * The field of an inline label.
     */
    static final @NotNull String LABEL_FIELD = "label";

    private final @NotNull PackSource source;
    private final @NotNull PackManifest manifest;
    private final @NotNull Map<@NotNull String, @NotNull PackInstructionType> instructionTypes;
    private final @NotNull List<@NotNull SoundType> soundTypes;
    private final @NotNull List<@NotNull ImageType> imageTypes;

    private final @NotNull List<@NotNull AnimationKind> kinds;

    /**
     * Creates a {@link PackAnimationReader} instance.
     *
     * @param source           the pack files
     * @param manifest         the pack manifest
     * @param instructionTypes the instruction types by keyword
     * @param soundTypes       the sound types of the pack, named by the sound ids
     * @param imageTypes       the image types of the pack, one per sprite sheet, named by the sheet ids
     * @throws IOException if a kind name is not a valid content id
     */
    PackAnimationReader(@NotNull PackSource source, @NotNull PackManifest manifest,
                        @NotNull Map<@NotNull String, @NotNull PackInstructionType> instructionTypes,
                        @NotNull List<@NotNull SoundType> soundTypes, @NotNull List<@NotNull ImageType> imageTypes) throws IOException {
        this.source           = source;
        this.manifest         = manifest;
        this.instructionTypes = instructionTypes;
        this.soundTypes       = soundTypes;
        this.imageTypes       = imageTypes;

        List<String> kindNames = manifest.getAnimationKinds();
        List<AnimationKind> packKinds = new ArrayList<>(kindNames.size());

        for (String kindName : kindNames) {
            try {
                packKinds.add(new AnimationKind(ContentId.parse(kindName, manifest.getNamespace())));
            } catch (IllegalArgumentException exception) {
                throw Exceptions.newIOException(exception, "{0}: invalid animation kind {1}.", source.getLocation(), kindName);
            }
        }

        this.kinds = List.copyOf(packKinds);
    }

    /**
     * Reads the library.
     *
     * @return the library
     * @throws IOException if a definition cannot be read or an animation is invalid
     */
    @NotNull AnimationLibrary read() throws IOException {
        List<AnimationProgram> programs = new ArrayList<>();
        List<AnimationSet> sets = new ArrayList<>();
        List<String> sheetIds = this.manifest.getSpriteSheetIds();

        for (String sheetId : sheetIds) {
            String definitionPath = this.manifest.getSpriteSheetPath(sheetId);
            JsonObjectReader definition = JsonObjectReader.parse(this.source.read(definitionPath), definitionPath);
            AnimationSet.Builder set = new AnimationSet.Builder(this.createId(sheetId, definitionPath));

            if (definition.has(ANIMATIONS_FIELD)) {
                this.readProgram(definition, sheetId, programs, set);
            }

            sets.add(set.build());
        }

        return new AnimationLibrary(this.kinds, programs, sets);
    }

    private void readProgram(@NotNull JsonObjectReader definition, @NotNull String sheetId, @NotNull List<@NotNull AnimationProgram> programs,
                             @NotNull AnimationSet.Builder set) throws IOException {
        JsonObjectReader animations = definition.getObject(ANIMATIONS_FIELD);
        int frameLimit = definition.getInt(PackSpriteSheetUtils.COLUMNS_FIELD);
        Map<String, Integer> labels = new LinkedHashMap<>();
        int length = 0;

        for (Object name : animations.getNames()) {
            String animationName = String.valueOf(name);
            List<?> elements = animations.getArray(animationName);

            if (elements.isEmpty()) {
                throw Exceptions.newIOException("{0}: the animation {1} is empty.", animations.getLocation(animationName), animationName);
            }

            this.addLabel(labels, animationName, length, animations.getLocation(animationName));

            for (int index = 0; index < elements.size(); index++) {
                JsonObjectReader element = JsonObjectReader.of(elements.get(index), animations.getLocation(animationName) + "[" + index + "]");
                String label = this.findInlineLabel(element);

                if (label != null) {
                    this.addLabel(labels, label, length, element.getLocation());
                } else {
                    length++;
                }
            }
        }

        if (length == 0) {
            throw Exceptions.newIOException("{0}: the sprite sheet {1} has animations without instructions.", animations.getLocation(), sheetId);
        }

        List<AnimationInstruction> instructions = new ArrayList<>(length);

        for (Object name : animations.getNames()) {
            String animationName = String.valueOf(name);
            List<?> elements = animations.getArray(animationName);

            for (int index = 0; index < elements.size(); index++) {
                JsonObjectReader element = JsonObjectReader.of(elements.get(index), animations.getLocation(animationName) + "[" + index + "]");

                if (this.findInlineLabel(element) == null) {
                    instructions.add(this.readInstruction(element, labels, frameLimit));
                }
            }
        }

        List<AnimationLabel> programLabels = new ArrayList<>(labels.size());

        for (Map.Entry<String, Integer> label : labels.entrySet()) {
            if (label.getValue() >= length) {
                throw Exceptions.newIOException("{0}: the label {1} is after the last instruction.", animations.getLocation(), label.getKey());
            }

            programLabels.add(new AnimationLabel(label.getKey(), label.getValue()));
        }

        AnimationProgram program = new AnimationProgram(this.createId(sheetId, animations.getLocation()), instructions, programLabels);

        programs.add(program);

        for (AnimationKind kind : this.kinds) {
            String kindName = kind.getId().getName();
            Integer start = labels.get(kindName);

            if (start != null && animations.has(kindName)) {
                set.setAnimation(kind, program, start);
            }
        }
    }

    private @NotNull ContentId createId(@NotNull String sheetId, @NotNull String location) throws IOException {
        try {
            return ContentId.of(this.manifest.getNamespace(), sheetId);
        } catch (IllegalArgumentException exception) {
            throw Exceptions.newIOException(exception, "{0}: the sprite sheet id {1} is not a valid content name.", location, sheetId);
        }
    }

    private void addLabel(@NotNull Map<@NotNull String, @NotNull Integer> labels, @NotNull String label, int position, @NotNull String location) throws IOException {
        if (label.isEmpty() || labels.putIfAbsent(label, position) != null) {
            throw Exceptions.newIOException("{0}: the label {1} is empty or defined twice.", location, label);
        }
    }

    private @Nullable String findInlineLabel(@NotNull JsonObjectReader element) throws IOException {
        if (!element.has(LABEL_FIELD)) {
            return null;
        }

        if (element.getNames().size() != 1) {
            throw Exceptions.newIOException("{0}: a label object holds only the label.", element.getLocation());
        }

        return element.getText(LABEL_FIELD);
    }

    private @NotNull AnimationInstruction readInstruction(@NotNull JsonObjectReader element, @NotNull Map<@NotNull String, @NotNull Integer> labels,
                                                          int frameLimit) throws IOException {
        PackInstructionType type = null;

        for (Object name : element.getNames()) {
            PackInstructionType named = this.instructionTypes.get(String.valueOf(name));

            if (named != null) {
                if (type != null) {
                    throw Exceptions.newIOException("{0}: an instruction has one keyword, found {1} and {2}.", element.getLocation(), type.getKeyword(),
                                                    named.getKeyword());
                }

                type = named;
            }
        }

        if (type == null) {
            throw Exceptions.newIOException("{0}: no instruction keyword in {1}.", element.getLocation(), element.getNames());
        }

        PackInstructionReader reader = new PackInstructionReader(element, type.getKeyword(), labels, this.soundTypes, this.imageTypes, frameLimit);

        return type.read(reader);
    }
}
