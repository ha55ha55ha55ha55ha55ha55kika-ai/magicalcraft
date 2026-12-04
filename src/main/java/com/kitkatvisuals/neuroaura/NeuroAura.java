package com.kitkatvisuals.neuroaura;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.util.InputUtil;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.text.Text;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Hand;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;
import org.lwjgl.glfw.GLFW;

import java.io.IOException;
import java.nio.file.Path;

/**
 * Client-side glue. Call NeuroAura.init() from the existing ClientModInitializer,
 * or let this class be registered as its own "client" entrypoint.
 */
public final class NeuroAura implements ClientModInitializer {
    // Tunables, not measured on any server.
    private static final int SAVE_EVERY_HITS = 25;
    private static final String CATEGORY = "category.kitkatvisuals.neuroaura";

    private static final NeuroAuraModel MODEL = new NeuroAuraModel();
    private static Path modelFile;
    private static KeyBinding toggleAuraKey;
    private static KeyBinding toggleLearnKey;
    private static KeyBinding openGuiKey;

    private static boolean auraOn = false;
    private static boolean learning = true;
    private static boolean auraIsAttacking = false;

    private static long tickCounter = 0;
    private static long lastHitTick = Long.MIN_VALUE;
    private static float prevYaw = Float.NaN;
    private static double turnSpeed = 0.0;
    private static int plannedGap = 10;
    private static double plannedCooldown = 0.95;
    private static long lastSavedAtHits = 0;
    private static boolean initialized = false;

    @Override
    public void onInitializeClient() {
        init();
    }

    public static synchronized void init() {
        if (initialized) return;
        initialized = true;

        modelFile = FabricLoader.getInstance().getConfigDir().resolve("kitkatvisuals").resolve("neuroaura.model");
        NeuroAuraConfig.load(FabricLoader.getInstance().getConfigDir().resolve("kitkatvisuals").resolve("neuroaura.properties"));
        MODEL.load(modelFile);
        lastSavedAtHits = MODEL.hits();

        toggleAuraKey = KeyBindingHelper.registerKeyBinding(new KeyBinding(
            "key.kitkatvisuals.neuroaura.toggle", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_RIGHT_BRACKET, CATEGORY));
        toggleLearnKey = KeyBindingHelper.registerKeyBinding(new KeyBinding(
            "key.kitkatvisuals.neuroaura.learn", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_LEFT_BRACKET, CATEGORY));
        openGuiKey = KeyBindingHelper.registerKeyBinding(new KeyBinding(
            "key.kitkatvisuals.neuroaura.gui", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_RIGHT_SHIFT, CATEGORY));

        AttackEntityCallback.EVENT.register((player, world, hand, entity, hit) -> {
            if (world.isClient) onPlayerAttack(player, entity);
            return ActionResult.PASS;
        });
        ClientTickEvents.END_CLIENT_TICK.register(NeuroAura::onTick);
        ClientLifecycleEvents.CLIENT_STOPPING.register(client -> saveModel());
    }

    public static boolean isAuraOn() { return auraOn; }
    public static boolean isLearning() { return learning; }
    public static void setLearning(boolean on) { learning = on; }
    public static long hits() { return MODEL.hits(); }

    /** Returns false (and stays off) when turning on without enough recorded hits. */
    public static boolean setAura(boolean on) {
        if (on && !MODEL.ready(NeuroAuraConfig.minHits)) return false;
        auraOn = on;
        return true;
    }

    private static void onPlayerAttack(PlayerEntity attacker, Entity entity) {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (auraIsAttacking || !learning || mc.player == null || attacker != mc.player) return;
        if (!(entity instanceof LivingEntity target) || !target.isAlive()) return;

        Vec3d eye = mc.player.getEyePos();
        Vec3d center = target.getBoundingBox().getCenter();
        Vec3d toTarget = center.subtract(eye);
        double distance = toTarget.length();
        if (distance > 6.0 || distance < 1e-3) return;

        double yawToCenter = AimMath.yawTo(toTarget.x, toTarget.z);
        double pitchToCenter = AimMath.pitchTo(toTarget.x, toTarget.y, toTarget.z);
        double offsetYaw = AimMath.wrapDegrees(mc.player.getYaw() - yawToCenter);
        double offsetPitch = mc.player.getPitch() - pitchToCenter;

        double[] speeds = AimMath.relativeSpeeds(toTarget.x, toTarget.z,
            target.getX() - target.prevX, target.getZ() - target.prevZ);
        double[] features = AimMath.features(distance, speeds[0], speeds[1], signedTurn(mc.player), mc.player.getPitch());

        int gap = lastHitTick == Long.MIN_VALUE ? -1 : (int) (tickCounter - lastHitTick);
        MODEL.recordHit(features, offsetYaw, offsetPitch,
            mc.player.getAttackCooldownProgress(0.5f), gap, turnSpeed);
        lastHitTick = tickCounter;

        if (MODEL.hits() - lastSavedAtHits >= SAVE_EVERY_HITS) saveModel();
    }

    private static double signedTurn(ClientPlayerEntity player) {
        return Float.isNaN(prevYaw) ? 0.0 : AimMath.wrapDegrees(player.getYaw() - prevYaw);
    }

    private static void onTick(MinecraftClient mc) {
        tickCounter++;
        ClientPlayerEntity player = mc.player;
        if (player == null || mc.world == null) {
            prevYaw = Float.NaN;
            return;
        }
        turnSpeed = Math.abs(signedTurn(player));

        while (openGuiKey.wasPressed()) {
            if (mc.currentScreen == null) mc.setScreen(new NeuroAuraScreen());
        }
        while (toggleLearnKey.wasPressed()) {
            learning = !learning;
            player.sendMessage(Text.literal("NeuroAura: learning " + (learning ? "ON" : "OFF")
                + " (" + MODEL.hits() + " hits)"), true);
        }
        while (toggleAuraKey.wasPressed()) {
            if (!auraOn && !MODEL.ready(NeuroAuraConfig.minHits)) {
                player.sendMessage(Text.literal("NeuroAura: need " + NeuroAuraConfig.minHits + " hits, have " + MODEL.hits()), true);
            } else {
                auraOn = !auraOn;
                player.sendMessage(Text.literal("NeuroAura: " + (auraOn ? "ON" : "OFF")), true);
            }
        }

        if (auraOn && mc.currentScreen == null && player.isAlive() && MODEL.ready(NeuroAuraConfig.minHits)) {
            runAura(mc, player);
        }
        prevYaw = player.getYaw();
    }

    private static void runAura(MinecraftClient mc, ClientPlayerEntity player) {
        LivingEntity target = pickTarget(mc, player);
        if (target == null) return;

        Vec3d eye = player.getEyePos();
        Vec3d center = target.getBoundingBox().getCenter();
        Vec3d toTarget = center.subtract(eye);
        double distance = toTarget.length();
        if (distance < 1e-3) return;

        double yawToCenter = AimMath.yawTo(toTarget.x, toTarget.z);
        double pitchToCenter = AimMath.pitchTo(toTarget.x, toTarget.y, toTarget.z);
        double[] speeds = AimMath.relativeSpeeds(toTarget.x, toTarget.z,
            target.getX() - target.prevX, target.getZ() - target.prevZ);
        double[] features = AimMath.features(distance, speeds[0], speeds[1], signedTurn(player), player.getPitch());
        double[] offset = MODEL.predictOffset(features);

        double goalYaw = yawToCenter + offset[0];
        double goalPitch = AimMath.clamp(pitchToCenter + offset[1], -90.0, 90.0);
        double step = MODEL.sampleTurnStep();
        player.setYaw((float) AimMath.stepToward(player.getYaw(), goalYaw, step));
        player.setPitch((float) AimMath.clamp(AimMath.stepToward(player.getPitch(), goalPitch, step), -90.0, 90.0));

        if (!crosshairOnTarget(player, target)) return;
        if (player.getAttackCooldownProgress(0.5f) < plannedCooldown) return;
        if (lastHitTick != Long.MIN_VALUE && tickCounter - lastHitTick < plannedGap) return;

        auraIsAttacking = true;
        try {
            mc.interactionManager.attackEntity(player, target);
            player.swingHand(Hand.MAIN_HAND);
        } finally {
            auraIsAttacking = false;
        }
        lastHitTick = tickCounter;
        plannedGap = Math.max(1, MODEL.sampleGapTicks());
        plannedCooldown = MODEL.sampleCooldownThreshold();
    }

    private static LivingEntity pickTarget(MinecraftClient mc, ClientPlayerEntity player) {
        Vec3d eye = player.getEyePos();
        LivingEntity best = null;
        double bestAngle = Double.MAX_VALUE;
        for (PlayerEntity other : mc.world.getPlayers()) {
            if (other == player || !other.isAlive() || other.isSpectator()) continue;
            Vec3d to = other.getBoundingBox().getCenter().subtract(eye);
            double dist = to.length();
            if (dist > NeuroAuraConfig.reach + 1.5 || dist < 1e-3) continue;
            double yawDiff = Math.abs(AimMath.wrapDegrees(AimMath.yawTo(to.x, to.z) - player.getYaw()));
            if (yawDiff > NeuroAuraConfig.fov / 2.0) continue;
            if (yawDiff < bestAngle) {
                bestAngle = yawDiff;
                best = other;
            }
        }
        return best;
    }

    private static boolean crosshairOnTarget(ClientPlayerEntity player, LivingEntity target) {
        Vec3d eye = player.getEyePos();
        Vec3d end = eye.add(player.getRotationVec(1.0f).multiply(NeuroAuraConfig.reach));
        Box box = target.getBoundingBox().expand(target.getTargetingMargin());
        return box.raycast(eye, end).isPresent();
    }

    private static void saveModel() {
        try {
            MODEL.save(modelFile);
            lastSavedAtHits = MODEL.hits();
        } catch (IOException e) {
            // keep playing; the next save attempt retries
        }
    }
}
