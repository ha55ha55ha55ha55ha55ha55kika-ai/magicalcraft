package com.kitkatvisuals.neuroaura;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.util.InputUtil;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.registry.tag.ItemTags;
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

    // Smooth aiming: the tick decides the goal, every rendered frame eases the camera toward it.
    private static boolean hasGoal = false;
    private static double goalYaw = 0.0;
    private static double goalPitch = 0.0;
    private static double offYaw = 0.0;
    private static double offPitch = 0.0;
    private static boolean haveOffset = false;
    private static long lastFrameNanos = 0;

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
        WorldRenderEvents.START.register(ctx -> onFrame(MinecraftClient.getInstance()));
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
        if (!on) { hasGoal = false; haveOffset = false; }
        return true;
    }

    private static void onPlayerAttack(PlayerEntity attacker, Entity entity) {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (auraIsAttacking || !learning || mc.player == null || attacker != mc.player) return;
        if (!(entity instanceof LivingEntity target) || !target.isAlive()) return;
        if (NeuroAuraConfig.weaponOnly && !holdingWeapon(mc.player)) return;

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
            hasGoal = false;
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
        } else if (mc.currentScreen == null) {
            hasGoal = false;
            haveOffset = false;
        }
        prevYaw = player.getYaw();
    }

    private static boolean holdingWeapon(PlayerEntity player) {
        ItemStack stack = player.getMainHandStack();
        return stack.isIn(ItemTags.SWORDS) || stack.isIn(ItemTags.AXES)
            || stack.isOf(Items.MACE) || stack.isOf(Items.TRIDENT);
    }

    private static void runAura(MinecraftClient mc, ClientPlayerEntity player) {
        hasGoal = false;
        if (NeuroAuraConfig.weaponOnly && !holdingWeapon(player)) {
            haveOffset = false;
            return;
        }
        LivingEntity target = pickTarget(mc, player);
        if (target == null) {
            haveOffset = false;
            return;
        }

        Vec3d eye = player.getEyePos();
        Vec3d center = target.getBoundingBox().getCenter();
        Vec3d toTarget = center.subtract(eye);
        double distance = toTarget.length();
        if (distance < 1e-3) return;

        double yawToCenter = AimMath.yawTo(toTarget.x, toTarget.z);
        double pitchToCenter = AimMath.pitchTo(toTarget.x, toTarget.y, toTarget.z);
        double[] speeds = AimMath.relativeSpeeds(toTarget.x, toTarget.z,
            target.getX() - target.prevX, target.getZ() - target.prevZ);
        // The model only saw hits up to 6 blocks, so cap the distance it is asked about.
        double[] features = AimMath.features(Math.min(distance, 6.0), speeds[0], speeds[1],
            signedTurn(player), player.getPitch());
        double[] offset = MODEL.predictOffset(features);

        // Low-pass the predicted offset so the aim point does not jitter from tick to tick.
        if (!haveOffset) {
            offYaw = offset[0];
            offPitch = offset[1];
            haveOffset = true;
        } else {
            offYaw += (offset[0] - offYaw) * 0.15;
            offPitch += (offset[1] - offPitch) * 0.15;
        }
        goalYaw = yawToCenter + offYaw;
        goalPitch = AimMath.clamp(pitchToCenter + offPitch, -90.0, 90.0);
        hasGoal = true;

        // Attacking is limited to normal reach, aiming is not.
        if (distance > NeuroAuraConfig.reach + 0.5) return;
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

    /** Runs every rendered frame: eases the view toward the goal, so there are no 20 Hz steps. */
    private static void onFrame(MinecraftClient mc) {
        long now = System.nanoTime();
        double dt = lastFrameNanos == 0 ? 0.0 : Math.min(0.1, (now - lastFrameNanos) / 1.0e9);
        lastFrameNanos = now;
        ClientPlayerEntity player = mc.player;
        if (!hasGoal || dt <= 0.0 || player == null || mc.world == null || mc.currentScreen != null) return;

        double k = 1.0 - Math.exp(-dt * NeuroAuraConfig.aimSpeed);
        double dyaw = AimMath.wrapDegrees(goalYaw - player.getYaw());
        double dpitch = goalPitch - player.getPitch();
        // changeLookDirection moves yaw/pitch and the previous values together, so the camera stays smooth.
        player.changeLookDirection(dyaw * k / 0.15, dpitch * k / 0.15);
    }

    private static LivingEntity pickTarget(MinecraftClient mc, ClientPlayerEntity player) {
        Vec3d eye = player.getEyePos();
        LivingEntity best = null;
        double bestAngle = Double.MAX_VALUE;
        for (PlayerEntity other : mc.world.getPlayers()) {
            if (other == player || !other.isAlive() || other.isSpectator()) continue;
            Vec3d to = other.getBoundingBox().getCenter().subtract(eye);
            double dist = to.length();
            if (dist > NeuroAuraConfig.aimRange || dist < 1e-3) continue;
            if (!player.canSee(other)) continue;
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
