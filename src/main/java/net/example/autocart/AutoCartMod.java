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
    private final Set<Integer> done = new HashSet<>();
    private final Map<Integer, BlockPos> landing = new HashMap<>();
    private final Map<Integer, Integer> stage = new HashMap<>();

    @Override
    public void onInitializeClient() {
        ClientTickEvents.END_CLIENT_TICK.register(this::tick);
    }

    private void tick(MinecraftClient mc) {
        if (mc.player == null || mc.world == null || mc.interactionManager == null) return;
        for (Entity e : mc.world.getEntities()) {
            if (!(e instanceof PersistentProjectileEntity p) || e instanceof TridentEntity) continue;
            if (p.getOwner() != mc.player || done.contains(p.getId())) continue;
            int id = p.getId();
            BlockPos pos = landing.get(id);
            if (pos == null) {
                if (slot(mc, Items.RAIL) < 0 || slot(mc, Items.TNT_MINECART) < 0) continue;
                pos = predict(mc, p);
                if (pos == null) { done.add(id); continue; }
                if (mc.player.squaredDistanceTo(Vec3d.ofCenter(pos)) > 20.25) continue;
                landing.put(id, pos);
                stage.put(id, 0);
            }
            if (stage.getOrDefault(id, 0) == 0) {
                int s = slot(mc, Items.RAIL);
                if (s < 0) { finish(id); continue; }
                int prev = mc.player.getInventory().selectedSlot;
                mc.player.getInventory().selectedSlot = s;
                if (place(mc, pos)) stage.put(id, 1); else finish(id);
                mc.player.getInventory().selectedSlot = prev;
            } else {
                int s = slot(mc, Items.TNT_MINECART);
                if (s >= 0) {
                    int prev = mc.player.getInventory().selectedSlot;
                    mc.player.getInventory().selectedSlot = s;
                    place(mc, pos);
                    mc.player.getInventory().selectedSlot = prev;
                }
                finish(id);
            }
        }
    }

    private void finish(int id) {
        done.add(id);
        landing.remove(id);
        stage.remove(id);
    }

    private BlockPos predict(MinecraftClient mc, PersistentProjectileEntity p) {
        Vec3d pos = p.getPos();
        Vec3d v = p.getVelocity();
        for (int i = 0; i < 100; i++) {
            Vec3d prev = pos;
            pos = pos.add(v);
            boolean water = mc.world.getBlockState(BlockPos.ofFloored(prev)).getFluidState().isIn(FluidTags.WATER);
            double d = water ? 0.6 : 0.99;
            v = new Vec3d(v.x * d, (v.y - 0.05) * d, v.z * d);
            BlockHitResult hit = mc.world.raycast(new RaycastContext(prev, pos, RaycastContext.ShapeType.COLLIDER, RaycastContext.FluidHandling.NONE, p));
            if (hit.getType() != HitResult.Type.MISS) {
                BlockPos base = hit.getBlockPos();
                BlockPos pref = base.offset(hit.getSide());
                return mc.world.getBlockState(pref).isReplaceable() ? pref : base.up();
            }
        }
        return null;
    }

    private boolean place(MinecraftClient mc, BlockPos pos) {
        BlockHitResult hit = new BlockHitResult(new Vec3d(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5), Direction.UP, pos.down(), false);
        ActionResult r = mc.interactionManager.interactBlock(mc.player, Hand.MAIN_HAND, hit);
        if (r.isAccepted()) { mc.player.swingHand(Hand.MAIN_HAND); return true; }
        return false;
    }

    private int slot(MinecraftClient mc, Item item) {
        for (int i = 0; i < 9; i++) if (mc.player.getInventory().getStack(i).isOf(item)) return i;
        return -1;
    }
}
