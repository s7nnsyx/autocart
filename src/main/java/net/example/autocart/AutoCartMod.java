package net.example.autocart;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.MinecraftClient;
import net.minecraft.entity.Entity;
import net.minecraft.entity.projectile.PersistentProjectileEntity;
import net.minecraft.entity.projectile.TridentEntity;
import net.minecraft.item.Item;
import net.minecraft.item.Items;
import net.minecraft.registry.tag.FluidTags;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.RaycastContext;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

public class AutoCartMod implements ClientModInitializer {

    private static final int MAX_PREDICTION_TICKS = 100;
    private static final double ARROW_GRAVITY = 0.05D;
    private static final double RANGE = 4.5D;

    private final Set<Integer> finishedArrows = new HashSet<>();
    private final Map<Integer, BlockPos> landingCache = new HashMap<>();
    private final Map<Integer, Integer> placeStages = new HashMap<>();

    @Override
    public void onInitializeClient() {
        ClientTickEvents.END_CLIENT_TICK.register(this::onClientTick);
    }

    private void onClientTick(MinecraftClient mc) {
        if (mc.player == null || mc.world == null || mc.interactionManager == null) return;

        for (Entity entity : mc.world.getEntities()) {
            if (!(entity instanceof PersistentProjectileEntity projectile) || entity instanceof TridentEntity) {
                continue;
            }

            if (projectile.getOwner() != mc.player) continue;

            int id = projectile.getId();
            if (finishedArrows.contains(id)) continue;

            BlockPos landingPos = landingCache.get(id);
            if (landingPos == null) {
                if (!hasRequiredItems(mc)) continue;

                BlockPos predicted = predictLanding(mc, projectile);
                if (predicted == null) {
                    finishArrow(id);
                    continue;
                }

                if (mc.player.squaredDistanceTo(Vec3d.ofCenter(predicted)) > RANGE * RANGE) {
                    continue;
                }

                landingPos = predicted;
                landingCache.put(id, landingPos);
                placeStages.put(id,
