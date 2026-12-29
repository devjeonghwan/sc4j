package org.fogofwarlabs.sc4j.launcher.ui.mods;

import java.util.List;
import java.util.function.Consumer;

import org.fogofwarlabs.sc4j.base.permission.Permission;
import org.fogofwarlabs.sc4j.launcher.i18n.LauncherTexts;
import org.fogofwarlabs.sc4j.launcher.ui.ButtonRole;
import org.fogofwarlabs.sc4j.launcher.ui.ButtonUtils;
import org.fogofwarlabs.sc4j.launcher.ui.LabelUtils;
import org.fogofwarlabs.sc4j.launcher.ui.LayoutUtils;
import org.fogofwarlabs.sc4j.launcher.ui.PromptViewUtils;
import org.fogofwarlabs.sc4j.launcher.ui.Spacing;
import org.jetbrains.annotations.NotNull;

import javafx.scene.control.Button;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;

/**
 * Lists what the user allowed a mod for always, with a button to remove each, in the mod's details ({@link ModDetailView}).
 */
final class ModPermissionList {
    private final @NotNull VBox root;

    /**
     * Creates a {@link ModPermissionList} instance.
     *
     * @param texts       the launcher texts of the display language
     * @param permissions the permissions, at least one
     * @param onRemove    removes a permission; the next run asks again
     */
    ModPermissionList(@NotNull LauncherTexts texts, @NotNull List<@NotNull Permission> permissions, @NotNull Consumer<@NotNull Permission> onRemove) {
        this.root = LayoutUtils.createColumn(Spacing.S, LabelUtils.createLabel(texts.get("detail.permissions"), "text-heading"));

        for (Permission permission : permissions) {
            VBox text = LayoutUtils.createColumn(Spacing.XS, LabelUtils.createLabel(PromptViewUtils.describe(texts, permission), "text-body"));
            Button remove = ButtonUtils.createSmallButton(texts.get("detail.permissions.remove"), ButtonRole.SECONDARY);
            HBox row = LayoutUtils.createRow(Spacing.S, text, remove);

            if (permission.findLocation() != null) {
                text.getChildren().add(PromptViewUtils.createDetail(texts, permission));
            }

            HBox.setHgrow(text, Priority.ALWAYS);
            remove.setOnAction(event -> onRemove.accept(permission));
            this.root.getChildren().add(row);
        }
    }

    /**
     * @return the list
     */
    @NotNull VBox getRoot() {
        return this.root;
    }
}
