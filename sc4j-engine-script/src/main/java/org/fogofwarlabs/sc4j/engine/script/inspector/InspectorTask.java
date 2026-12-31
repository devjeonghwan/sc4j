package org.fogofwarlabs.sc4j.engine.script.inspector;

import org.jetbrains.annotations.Nullable;

/**
 * Represents a task of the queue of a {@link ScriptInspector}. A task of the script machine runs between the calls of the attached target's
 * machine or within a pause of its debugger; a task of an added domain runs between the calls only, also while no target is attached.
 */
interface InspectorTask {
    /**
     * @return {@code true} if the task is one of the script machine, {@code false} if it is one of an added domain
     */
    boolean isScriptTask();

    /**
     * Runs the task.
     *
     * @param target the attached target, or {@code null} if a task of an added domain runs while none is attached
     */
    void run(@Nullable InspectedTarget target);
}
