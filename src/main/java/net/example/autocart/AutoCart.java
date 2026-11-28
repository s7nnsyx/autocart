package net.example.autocart;

import net.fabricmc.api.ModInitializer;

public class AutoCart implements ModInitializer {
    @Override
    public void onInitialize() {
        // Главная инициализация мода
        package net.example.autocart;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.MinecraftClient;
import net.minecraft.entity.Entity;
import net.minecraft.entity.projectile.PersistentProjectileEntity;
import net.minecraft.entity.projectile.TridentEntity;
import net.minecraft.item.Item;
import net.minecraft.item.Items;
import net.minecraft.registry.tag.BlockTags;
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
            if (!(entity instanceof PersistentProjectileEntity projectile) || projectile instanceof TridentEntity) {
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
                    finishedArrows.add(id);
                    continue;
                }

                if (mc.player.squaredDistanceTo(Vec3d.ofCenter(predicted)) > RANGE * RANGE) {
                    continue; 
                }

                landingPos = predicted;
                landingCache.put(id, landingPos);
                placeStages.put(id, 0);
            }

            int stage = placeStages.getOrDefault(id, 0);
            if (stage == 0) {
                int railSlot = findItemInHotbar(mc, Items.RAIL);
                if (railSlot == -1) {
                    finishArrow(id);
                    continue;
                }
                
                int prevSlot = mc.player.getInventory().selectedSlot;
                mc.player.getInventory().selectedSlot = railSlot;
                
                if (placeBlock(mc, landingPos)) {
                    placeStages.put(id, 1);
                } else {
                    finishArrow(id);
                }
                mc.player.getInventory().selectedSlot = prevSlot;
            } 
            else if (stage == 1) {
                int cartSlot = findItemInHotbar(mc, Items.TNT_MINECART);
                if (cartSlot == -1) {
                    finishArrow(id);
                    continue;
                }
                
                int prevSlot = mc.player.getInventory().selectedSlot;
                mc.player.getInventory().selectedSlot = cartSlot;
                
                placeBlock(mc, landingPos);
                finishArrow(id);
                
                mc.player.getInventory().selectedSlot = prevSlot;
            }
        }
    }

    private void finishArrow(int id) {
        finishedArrows.add(id);
        landingCache.remove(id);
        placeStages.remove(id);
    }

    private BlockPos predictLanding(MinecraftClient mc, PersistentProjectileEntity arrow) {
        Vec3d pos = arrow.getPos();
        Vec3d motion = arrow.getVelocity();

        for (int tick = 1; tick <= MAX_PREDICTION_TICKS; tick++) {
            Vec3d prevPos = pos;
            pos = pos.add(motion);
            
            boolean inWater = mc.world.getBlockState(BlockPos.ofFloored(prevPos)).getFluidState().isIn(FluidTags.WATER);
            double drag = inWater ? 0.6D : 0.99D;
            motion = new Vec3d(motion.x * drag, (motion.y - ARROW_GRAVITY) * drag, motion.z * drag);

            BlockHitResult hit = mc.world.raycast(new RaycastContext(
                prevPos, pos, RaycastContext.ShapeType.COLLIDER, RaycastContext.FluidHandling.NONE, arrow));

            if (hit.getType() != HitResult.Type.MISS) {
                BlockPos basePos = hit.getBlockPos();
                BlockPos preferred = basePos.offset(hit.getSide());
                
                if (mc.world.getBlockState(preferred).isReplaceable()) {
                    return preferred;
                }
                return basePos.up();
            }
        }
        return null;
    }

    private boolean placeBlock(MinecraftClient mc, BlockPos pos) {
        BlockPos support = pos.down();
        BlockHitResult hitResult = new BlockHitResult(
            new Vec3d(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5), Direction.UP, support, false
        );
        ActionResult result = mc.interactionManager.interactBlock(mc.player, Hand.MAIN_HAND, hitResult);
        if (result.isAccepted()) {
            mc.player.swingHand(Hand.MAIN_HAND);
            return true;
        }
        return false;
    }

    private boolean hasRequiredItems(MinecraftClient mc) {
        return findItemInHotbar(mc, Items.RAIL) != -1 && findItemInHotbar(mc, Items.TNT_MINECART) != -1;
    }

    private int findItemInHotbar(MinecraftClient mc, Item item) {
        for (int i = 0; i < 9; i++) {
            if (mc.player.getInventory().getStack(i).isOf(item)) return i;
        }
        return -1;
    }
}

    }
}
