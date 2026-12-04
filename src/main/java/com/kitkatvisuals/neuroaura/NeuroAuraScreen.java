package com.kitkatvisuals.neuroaura;

import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.SliderWidget;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.text.Text;

import java.util.List;
import java.util.function.DoubleConsumer;

/** Settings and profile screen. Opens with the GUI key (Right Shift by default). */
public final class NeuroAuraScreen extends Screen {
    private ButtonWidget profileButton;
    private ButtonWidget auraButton;
    private ButtonWidget recordButton;
    private ButtonWidget weaponButton;
    private TextFieldWidget nameField;
    private List<String> profiles = List.of();
    private String status = "";
    private int statusColor = 0xFF5555;

    public NeuroAuraScreen() {
        super(Text.literal("NeuroAura"));
    }

    @Override
    protected void init() {
        int w = 150, h = 20, gap = 24, colGap = 6;
        int fullW = w * 2 + colGap;
        int xl = this.width / 2 - w - colGap / 2;
        int xr = this.width / 2 + colGap / 2;
        int y = this.height / 2 - 84;

        profiles = NeuroAuraProfiles.list(NeuroAura.profilesDir());

        // row 0: profile picker (click = next profile)
        profileButton = this.addDrawableChild(ButtonWidget.builder(profileText(), b -> cycleProfile())
            .dimensions(xl, y, fullW, h).build());

        // row 1: new profile name + Create
        nameField = new TextFieldWidget(this.textRenderer, xl, y + gap, 200, h, Text.literal("Profile name"));
        nameField.setMaxLength(NeuroAuraProfiles.MAX_NAME);
        nameField.setTextPredicate(NeuroAuraProfiles::allowedText);
        this.addDrawableChild(nameField);
        this.addDrawableChild(ButtonWidget.builder(Text.literal("Create"), b -> createProfile())
            .dimensions(xl + 206, y + gap, fullW - 206, h).build());

        // row 2: aura and recording switches
        auraButton = this.addDrawableChild(ButtonWidget.builder(auraText(), b -> {
            if (NeuroAura.isAuraOn()) {
                NeuroAura.setAura(false);
                setStatus("", false);
            } else if (!NeuroAura.setAura(true)) {
                setStatus(NeuroAura.auraBlockReason(), true);
            } else {
                setStatus("", false);
            }
            refreshTexts();
        }).dimensions(xl, y + gap * 2, w, h).build());

        recordButton = this.addDrawableChild(ButtonWidget.builder(recordText(), b -> {
            if (!NeuroAura.setRecording(!NeuroAura.isRecording())) {
                setStatus("Select or create a profile first", true);
            } else {
                setStatus("", false);
            }
            refreshTexts();
        }).dimensions(xr, y + gap * 2, w, h).build());

        // rows 3-5: options
        weaponButton = this.addDrawableChild(ButtonWidget.builder(weaponText(), b -> {
            NeuroAuraConfig.weaponOnly = !NeuroAuraConfig.weaponOnly;
            b.setMessage(weaponText());
        }).dimensions(xl, y + gap * 3, w, h).build());

        this.addDrawableChild(new ValueSlider(xr, y + gap * 3, w, h, "Hit reach", NeuroAuraConfig.REACH_MIN,
            NeuroAuraConfig.REACH_MAX, false, NeuroAuraConfig.reach, v -> NeuroAuraConfig.reach = v));
        this.addDrawableChild(new ValueSlider(xl, y + gap * 4, w, h, "Aim range", NeuroAuraConfig.RANGE_MIN,
            NeuroAuraConfig.RANGE_MAX, false, NeuroAuraConfig.aimRange, v -> NeuroAuraConfig.aimRange = v));
        this.addDrawableChild(new ValueSlider(xr, y + gap * 4, w, h, "Aim speed", NeuroAuraConfig.SPEED_MIN,
            NeuroAuraConfig.SPEED_MAX, false, NeuroAuraConfig.aimSpeed, v -> NeuroAuraConfig.aimSpeed = v));
        this.addDrawableChild(new ValueSlider(xl, y + gap * 5, w, h, "FOV", NeuroAuraConfig.FOV_MIN,
            NeuroAuraConfig.FOV_MAX, true, NeuroAuraConfig.fov, v -> NeuroAuraConfig.fov = v));

        this.addDrawableChild(ButtonWidget.builder(Text.literal("Done"), b -> this.close())
            .dimensions(xr, y + gap * 5, w, h).build());
    }

    private void cycleProfile() {
        if (profiles.isEmpty()) {
            setStatus("No profiles yet: type a name and press Create", true);
            return;
        }
        int next = (profiles.indexOf(NeuroAura.profileName()) + 1) % profiles.size();
        String error = NeuroAura.selectProfile(profiles.get(next));
        setStatus(error == null ? "" : error, error != null);
        refreshTexts();
    }

    private void createProfile() {
        String error = NeuroAura.createProfile(nameField.getText());
        if (error != null) {
            setStatus(error, true);
            return;
        }
        profiles = NeuroAuraProfiles.list(NeuroAura.profilesDir());
        nameField.setText("");
        setStatus("Created and selected: " + NeuroAura.profileName(), false);
        refreshTexts();
    }

    private void setStatus(String text, boolean error) {
        status = text == null ? "" : text;
        statusColor = error ? 0xFF5555 : 0x55FF55;
    }

    private void refreshTexts() {
        profileButton.setMessage(profileText());
        auraButton.setMessage(auraText());
        recordButton.setMessage(recordText());
    }

    private static Text profileText() {
        String name = NeuroAura.profileName();
        return Text.literal("Profile: " + (name == null ? "none" : name) + " (click: next)");
    }

    private static Text auraText() {
        return Text.literal("Aura: " + (NeuroAura.isAuraOn() ? "ON" : "OFF"));
    }

    private static Text recordText() {
        return Text.literal("Recording: " + (NeuroAura.isRecording() ? "ON" : "OFF"));
    }

    private static Text weaponText() {
        return Text.literal("Weapon only: " + (NeuroAuraConfig.weaponOnly ? "ON" : "OFF"));
    }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        super.render(context, mouseX, mouseY, delta);
        int cx = this.width / 2;
        int top = this.height / 2 - 84;
        String name = NeuroAura.profileName();
        context.drawCenteredTextWithShadow(this.textRenderer, this.title, cx, top - 26, 0xFFFFFF);
        context.drawCenteredTextWithShadow(this.textRenderer,
            Text.literal(name == null ? "No profile selected" : "[" + name + "] recorded hits: " + NeuroAura.hits()),
            cx, top - 13, 0xAAAAAA);
        if (!status.isEmpty()) {
            context.drawCenteredTextWithShadow(this.textRenderer, Text.literal(status), cx, top + 24 * 6 + 4, statusColor);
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
