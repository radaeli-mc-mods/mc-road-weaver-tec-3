package net.shiroha233.roadweaver.client.render;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/**
 * Shared screen base that keeps RoadWeaver UI backgrounds deterministic: nothing is drawn behind the screen.
 */
public abstract class RoadWeaverScreen extends Screen {
    protected RoadWeaverScreen(Component title) {
        super(title);
    }

    @Override
    public void renderBackground(GuiGraphics graphics) {
    }
}
