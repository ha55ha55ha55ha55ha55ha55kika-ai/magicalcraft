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
    private ButtonWidget weaponButton;
    private String status = "";

    public NeuroAuraScreen() {
        super(Text.literal("NeuroAura"));
    }

    @Override
    protected void init() {
        int w = 150, h = 20, gap = 24, colGap = 6;
        int xl = this.width / 2 - w - colGap / 2;
        int xr = this.width / 2 + colGap / 2;
        int y = this.height / 2 - 52;

        // left column: switches and the hit threshold
        auraButton = this.addDrawableChild(ButtonWidget.builder(auraText(), b -> {
            if (!NeuroAura.setAura(!NeuroAura.isAuraOn())) {
                status = "Need " + NeuroAuraConfig.minHits + " hits, have " + NeuroAura.hits();
            } else {
                status = "";
            }
            b.setMessage(auraText());
        }).dimensions(xl, y, w, h).build());

        learnButton = this.addDrawableChild(ButtonWidget.builder(learnText(), b -> {
            NeuroAura.setLearning(!NeuroAura.isLearning());
            b.setMessage(learnText());
        }).dimensions(xl, y + gap, w, h).build());

        weaponButton = this.addDrawableChild(ButtonWidget.builder(weaponText(), b -> {
            NeuroAuraConfig.weaponOnly = !NeuroAuraConfig.weaponOnly;
            b.setMessage(weaponText());
        }).dimensions(xl, y + gap * 2, w, h).build());

        this.addDrawableChild(new ValueSlider(xl, y + gap * 3, w, h, "Min hits", NeuroAuraConfig.MIN_HITS_MIN,
            NeuroAuraConfig.MIN_HITS_MAX, true, NeuroAuraConfig.minHits, v -> NeuroAuraConfig.minHits = (int) v));

        // right column: aiming
        this.addDrawableChild(new ValueSlider(xr, y, w, h, "Hit reach", NeuroAuraConfig.REACH_MIN,
            NeuroAuraConfig.REACH_MAX, false, NeuroAuraConfig.reach, v -> NeuroAuraConfig.reach = v));
        this.addDrawableChild(new ValueSlider(xr, y + gap, w, h, "Aim range", NeuroAuraConfig.RANGE_MIN,
            NeuroAuraConfig.RANGE_MAX, false, NeuroAuraConfig.aimRange, v -> NeuroAuraConfig.aimRange = v));
        this.addDrawableChild(new ValueSlider(xr, y + gap * 2, w, h, "Aim speed", NeuroAuraConfig.SPEED_MIN,
            NeuroAuraConfig.SPEED_MAX, false, NeuroAuraConfig.aimSpeed, v -> NeuroAuraConfig.aimSpeed = v));
        this.addDrawableChild(new ValueSlider(xr, y + gap * 3, w, h, "FOV", NeuroAuraConfig.FOV_MIN,
            NeuroAuraConfig.FOV_MAX, true, NeuroAuraConfig.fov, v -> NeuroAuraConfig.fov = v));

        this.addDrawableChild(ButtonWidget.builder(Text.literal("Done"), b -> this.close())
            .dimensions(this.width / 2 - 75, y + gap * 4 + 6, 150, h).build());
    }

    private static Text auraText() {
        return Text.literal("Aura: " + (NeuroAura.isAuraOn() ? "ON" : "OFF"));
    }

    private static Text learnText() {
        return Text.literal("Learning: " + (NeuroAura.isLearning() ? "ON" : "OFF"));
    }

    private static Text weaponText() {
        return Text.literal("Weapon only: " + (NeuroAuraConfig.weaponOnly ? "ON" : "OFF"));
    }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        super.render(context, mouseX, mouseY, delta);
        int cx = this.width / 2;
        int top = this.height / 2 - 52;
        context.drawCenteredTextWithShadow(this.textRenderer, this.title, cx, top - 28, 0xFFFFFF);
        context.drawCenteredTextWithShadow(this.textRenderer,
            Text.literal("Recorded hits: " + NeuroAura.hits() + " / " + NeuroAuraConfig.minHits), cx, top - 14, 0xAAAAAA);
        if (!status.isEmpty()) {
            context.drawCenteredTextWithShadow(this.textRenderer, Text.literal(status), cx, top + 24 * 4 + 32, 0xFF5555);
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
