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

    // The aura can run as soon as the selected profile holds this many recorded hits.
    // Few hits means a rough imitation; quality grows with the amount of recorded play.
    private static final int MIN_HITS_TO_RUN = 1;

    private static NeuroAuraModel model = new NeuroAuraModel();
    private static Path profilesDir;
    private static String profileName = null;
    private static KeyBinding toggleAuraKey;
    private static KeyBinding toggleLearnKey;
    private static KeyBinding openGuiKey;

    private static boolean auraOn = false;
    private static boolean recording = false;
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

        Path base = FabricLoader.getInstance().getConfigDir().resolve("kitkatvisuals");
        profilesDir = base.resolve("neuroaura-profiles");
        NeuroAuraConfig.load(base.resolve("neuroaura.properties"));
        NeuroAuraProfiles.migrateLegacy(base.resolve("neuroaura.model"), profilesDir);
        String saved = NeuroAuraConfig.profile == null ? null : NeuroAuraProfiles.find(profilesDir, NeuroAuraConfig.profile);
        if (saved != null) loadProfile(saved);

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
    public static boolean isRecording() { return recording; }
    public static long hits() { return model.hits(); }
    public static String profileName() { return profileName; }
    public static Path profilesDir() { return profilesDir; }

    /** Null when the aura may be turned on, otherwise the reason it may not. */
    public static String auraBlockReason() {
        if (profileName == null) return "No profile selected";
        if (!model.ready(MIN_HITS_TO_RUN)) return "Profile is empty, record some hits first";
        return null;
    }

    /** Returns false (and stays off) when turning on without a usable profile. */
    public static boolean setAura(boolean on) {
        if (on && auraBlockReason() != null) return false;
        auraOn = on;
        if (!on) { hasGoal = false; haveOffset = false; }
        return true;
    }

    /** Starts or stops recording into the selected profile. Returns false when no profile is selected. Stopping saves the profile. */
    public static boolean setRecording(boolean on) {
        if (on && profileName == null) return false;
        if (recording == on) return true;
        recording = on;
        lastHitTick = Long.MIN_VALUE;
        if (!on) saveModel();
        return true;
    }

    /** Switches to an existing profile. Returns null on success, otherwise an error text. */
    public static String selectProfile(String name) {
        String actual = NeuroAuraProfiles.find(profilesDir, name);
        if (actual == null) return "No such profile";
        setRecording(false);
        saveModel();
        loadProfile(actual);
        if (auraOn && auraBlockReason() != null) auraOn = false;
        NeuroAuraConfig.profile = actual;
        NeuroAuraConfig.save();
        return null;
    }

    /** Creates an empty profile and selects it. Returns null on success, otherwise an error text. */
    public static String createProfile(String raw) {
        String name = NeuroAuraProfiles.sanitize(raw);
        if (name == null) return "Bad name: letters, digits, _ and -, up to " + NeuroAuraProfiles.MAX_NAME;
        if (NeuroAuraProfiles.find(profilesDir, name) != null) return "Profile already exists";
        setRecording(false);
        saveModel();
        try {
            new NeuroAuraModel().save(NeuroAuraProfiles.file(profilesDir, name));
        } catch (IOException e) {
            return "Cannot write the profile file";
        }
        return selectProfile(name);
    }

    private static void loadProfile(String name) {
        NeuroAuraModel fresh = new NeuroAuraModel();
        fresh.load(NeuroAuraProfiles.file(profilesDir, name)); // false = missing or invalid file: the profile starts empty
        model = fresh;
        profileName = name;
        lastSavedAtHits = model.hits();
        lastHitTick = Long.MIN_VALUE;
        plannedGap = 10;
        plannedCooldown = 0.95;
        hasGoal = false;
        haveOffset = false;
    }

    private static void onPlayerAttack(PlayerEntity attacker, Entity entity) {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (auraIsAttacking || auraOn || !recording || profileName == null || mc.player == null || attacker != mc.player) return;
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
        model.recordHit(features, offsetYaw, offsetPitch,
            mc.player.getAttackCooldownProgress(0.5f), gap, turnSpeed);
        lastHitTick = tickCounter;

        if (model.hits() - lastSavedAtHits >= SAVE_EVERY_HITS) saveModel();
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
            if (!setRecording(!recording)) {
                player.sendMessage(Text.literal("NeuroAura: select or create a profile first (settings screen)"), true);
            } else {
                player.sendMessage(Text.literal("NeuroAura: recording " + (recording ? "ON" : "OFF")
                    + " [" + profileName + "] (" + model.hits() + " hits)"), true);
            }
        }
        while (toggleAuraKey.wasPressed()) {
            String reason = auraOn ? null : auraBlockReason();
            if (reason != null) {
                player.sendMessage(Text.literal("NeuroAura: " + reason), true);
            } else {
                auraOn = !auraOn;
                player.sendMessage(Text.literal("NeuroAura: " + (auraOn ? "ON" : "OFF")), true);
            }
        }

        if (auraOn && mc.currentScreen == null && player.isAlive() && model.ready(MIN_HITS_TO_RUN)) {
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
        double[] offset = model.predictOffset(features);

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
        plannedGap = Math.max(1, model.sampleGapTicks());
        plannedCooldown = model.sampleCooldownThreshold();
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
        if (profileName == null) return;
        try {
            model.save(NeuroAuraProfiles.file(profilesDir, profileName));
            lastSavedAtHits = model.hits();
        } catch (IOException e) {
            // keep playing; the next save attempt retries
        }
    }
}
