package com.kitkatvisuals.neuroaura;

import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.SliderWidget;
import net.minecraft.text.Text;

import java.util.function.DoubleConsumer;

/** Settings screen. Opens with the GUI key (Right Shift by default). */
public final class NeuroAuraScreen extends Screen {
    private ButtonWidget auraButton;
    private ButtonWidget learnButton;
    private String status = "";

    public NeuroAuraScreen() {
        super(Text.literal("NeuroAura"));
    }

    @Override
    protected void init() {
        int w = 200, h = 20, gap = 24;
        int x = this.width / 2 - w / 2;
        int y = this.height / 2 - 90;

        auraButton = this.addDrawableChild(ButtonWidget.builder(auraText(), b -> {
            boolean wantOn = !NeuroAura.isAuraOn();
            if (!NeuroAura.setAura(wantOn)) {
                status = "Need " + NeuroAuraConfig.minHits + " hits, have " + NeuroAura.hits();
            } else {
                status = "";
            }
            b.setMessage(auraText());
        }).dimensions(x, y, w, h).build());

        learnButton = this.addDrawableChild(ButtonWidget.builder(learnText(), b -> {
            NeuroAura.setLearning(!NeuroAura.isLearning());
            b.setMessage(learnText());
        }).dimensions(x, y + gap, w, h).build());

        this.addDrawableChild(new ValueSlider(x, y + gap * 2, w, h, "Reach", NeuroAuraConfig.REACH_MIN,
            NeuroAuraConfig.REACH_MAX, false, NeuroAuraConfig.reach, v -> NeuroAuraConfig.reach = v));
        this.addDrawableChild(new ValueSlider(x, y + gap * 3, w, h, "FOV", NeuroAuraConfig.FOV_MIN,
            NeuroAuraConfig.FOV_MAX, true, NeuroAuraConfig.fov, v -> NeuroAuraConfig.fov = v));
        this.addDrawableChild(new ValueSlider(x, y + gap * 4, w, h, "Min hits", NeuroAuraConfig.MIN_HITS_MIN,
            NeuroAuraConfig.MIN_HITS_MAX, true, NeuroAuraConfig.minHits, v -> NeuroAuraConfig.minHits = (int) v));

        this.addDrawableChild(ButtonWidget.builder(Text.literal("Done"), b -> this.close())
            .dimensions(x, y + gap * 5 + 8, w, h).build());
    }

    private static Text auraText() {
        return Text.literal("Aura: " + (NeuroAura.isAuraOn() ? "ON" : "OFF"));
    }

    private static Text learnText() {
        return Text.literal("Learning: " + (NeuroAura.isLearning() ? "ON" : "OFF"));
    }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        super.render(context, mouseX, mouseY, delta);
        int cx = this.width / 2;
        int top = this.height / 2 - 90;
        context.drawCenteredTextWithShadow(this.textRenderer, this.title, cx, top - 28, 0xFFFFFF);
        context.drawCenteredTextWithShadow(this.textRenderer,
            Text.literal("Recorded hits: " + NeuroAura.hits() + " / " + NeuroAuraConfig.minHits), cx, top - 14, 0xAAAAAA);
        if (!status.isEmpty()) {
            context.drawCenteredTextWithShadow(this.textRenderer, Text.literal(status), cx, top + 24 * 5 + 36, 0xFF5555);
        }
    }

    @Override
    public void removed() {
        NeuroAuraConfig.save();
    }

    private static final class ValueSlider extends SliderWidget {
        private final String label;
        private final double min;
        private final double max;
        private final boolean integer;
        private final DoubleConsumer setter;

        ValueSlider(int x, int y, int w, int h, String label, double min, double max,
                    boolean integer, double current, DoubleConsumer setter) {
            super(x, y, w, h, Text.empty(), (current - min) / (max - min));
            this.label = label;
            this.min = min;
            this.max = max;
            this.integer = integer;
            this.setter = setter;
            this.updateMessage();
        }

        private double actual() {
            double v = min + (max - min) * this.value;
            return integer ? Math.round(v) : Math.round(v * 10.0) / 10.0;
        }

        @Override
        protected void updateMessage() {
            double v = actual();
            this.setMessage(Text.literal(label + ": " + (integer ? String.valueOf((long) v) : String.valueOf(v))));
        }

        @Override
        protected void applyValue() {
            setter.accept(actual());
        }
    }
}
