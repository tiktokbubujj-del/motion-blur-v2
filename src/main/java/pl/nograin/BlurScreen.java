package pl.nograin;

import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.SliderWidget;
import net.minecraft.text.Text;

public class BlurScreen extends Screen {
    public BlurScreen() { super(Text.literal("Motion blur")); }

    @Override
    protected void init() {
        SliderWidget slider = new SliderWidget(width / 2 - 100, height / 2 - 10, 200, 20,
                Text.empty(), MotionBlur.strength) {
            { updateMessage(); }

            @Override
            protected void updateMessage() {
                setMessage(Text.literal("Motion blur: " + Math.round(value * 100) + "%"));
            }

            @Override
            protected void applyValue() { MotionBlur.strength = value; }
        };
        addDrawableChild(slider);
    }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        super.render(context, mouseX, mouseY, delta);
        context.drawCenteredTextWithShadow(textRenderer, title, width / 2, height / 2 - 30, 0xFFFFFF);
    }

    @Override
    public void removed() { MotionBlur.save(); }

    @Override
    public boolean shouldPause() { return false; }
}
