package net.shiroha233.roadweaver.client.config;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.ContainerObjectSelectionList;

/**
 * Minecraft 1.20.1 draws tiled dirt behind and around its lists, so that is switched off and the list draws the same
 * flat background and separators as on newer versions.
 */
public abstract class RoadWeaverSelectionList<E extends ContainerObjectSelectionList.Entry<E>> extends ContainerObjectSelectionList<E> {
    private static final int DEFAULT_BACKGROUND = 0xAA101216;
    private static final int SEPARATOR_DARK = 0xBF000000;
    private static final int SEPARATOR_LIGHT = 0x33FFFFFF;

    private final int rowWidthPadding;
    private boolean fillBackground = true;
    private boolean separators = true;
    private int backgroundColor = DEFAULT_BACKGROUND;

    protected RoadWeaverSelectionList(Minecraft minecraft, int width, int height, int top, int rowHeight, int rowWidthPadding) {
        super(minecraft, width, height, top, top + height, rowHeight);
        this.rowWidthPadding = rowWidthPadding;
        super.setRenderBackground(false);
        super.setRenderTopAndBottom(false);
    }

    @Override
    public void setRenderBackground(boolean renderBackground) {
        this.fillBackground = renderBackground;
    }

    @Override
    public void setRenderTopAndBottom(boolean renderTopAndBottom) {
        this.separators = renderTopAndBottom;
    }

    public void setBackgroundColor(int backgroundColor) {
        this.backgroundColor = backgroundColor;
    }

    @Override
    public int getRowWidth() {
        return width - rowWidthPadding;
    }

    @Override
    protected int getScrollbarPosition() {
        return getRowLeft() + getRowWidth() + 6;
    }

    @Override
    protected void renderBackground(GuiGraphics graphics) {
        if (fillBackground) {
            graphics.fill(x0, y0, x1, y1, backgroundColor);
        }
    }

    @Override
    protected void renderDecorations(GuiGraphics graphics, int mouseX, int mouseY) {
        if (separators) {
            graphics.fill(x0, y0 - 2, x1, y0 - 1, SEPARATOR_LIGHT);
            graphics.fill(x0, y0 - 1, x1, y0, SEPARATOR_DARK);
            graphics.fill(x0, y1, x1, y1 + 1, SEPARATOR_DARK);
            graphics.fill(x0, y1 + 1, x1, y1 + 2, SEPARATOR_LIGHT);
        }
    }
}
