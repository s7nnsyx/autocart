package net.example.autocart;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.protocol.game.ServerboundSetCarriedItemPacket;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;

public class AutoCartMod implements ClientModInitializer {
    private static final Logger LOGGER = LoggerFactory.getLogger("autocart");
    private static final int TIMEOUT_TICKS = 40;
    private static final double MAX_REACH = 4.5;

    private final Set<Integer> seen = new HashSet<>();
    private final Map<Integer, Pending> pending = new HashMap<>();

    private static class Pending {
        final BlockPos pos;
        int age = 0;

        Pending(BlockPos pos) {
            this.pos = pos;
        }
    }

    @Override
    public void onInitializeClient() {
        LOGGER.info("[AutoCart] client module initialized");
        ClientTickEvents.END_CLIENT_TICK.register(this::tick);
    }

    private void tick(Minecraft mc) {
        if (mc.player == null || mc.level == null || mc.gameMode == null) return;

        // 1. Для каждой своей стрелы в полёте предсказываем точку приземления и ставим рельс
        for (Entity e : mc.level.entitiesForRendering()) {
            if (!(e instanceof Projectile p)) continue;
            if (p.getOwner() != mc.player) continue;

            int id = p.getId();
            if (seen.contains(id)) continue;

            String cls = e.getClass().getName();
            if (!e.getClass().getSimpleName().equals("Arrow")) {
                LOGGER.info("[AutoCart] own projectile skipped, class={}", cls);
                seen.add(id);
                continue;
            }

            LOGGER.info("[AutoCart] own arrow id={} class={} at {}", id, cls, p.position());

            if (slot(mc, Items.RAIL) < 0 || slot(mc, Items.TNT_MINECART) < 0) {
                LOGGER.info("[AutoCart] rail or TNT minecart missing in hotbar (slots 1-9)");
                continue;
            }

            BlockPos pos = predict(mc, p);
            if (pos == null) {
                LOGGER.info("[AutoCart] landing point not found within 100 steps");
                seen.add(id);
                continue;
            }

            double dist = Math.sqrt(mc.player.distanceToSqr(Vec3.atCenterOf(pos)));
            if (dist > MAX_REACH) {
                LOGGER.info("[AutoCart] landing {} is {} blocks away, max {}",
                        pos, String.format("%.1f", dist), MAX_REACH);
                continue;
            }

            seen.add(id);
            LOGGER.info("[AutoCart] landing point {}, placing rail", pos);
            if (useItemOn(mc, Items.RAIL, pos.below(), Vec3.atCenterOf(pos.below()).add(0, 0.5, 0))) {
                pending.put(id, new Pending(pos));
            } else {
                LOGGER.info("[AutoCart] rail placement failed");
            }
        }

        // 2. Ставим вагонетку на рельс, когда тот появился в мире
        Iterator<Map.Entry<Integer, Pending>> it = pending.entrySet().iterator();
        while (it.hasNext()) {
            Pending p = it.next().getValue();
            p.age++;
            if (p.age < 2) continue; // даём клиенту обновить блоки
            boolean placed = useItemOn(mc, Items.TNT_MINECART, p.pos, Vec3.atCenterOf(p.pos));
            LOGGER.info("[AutoCart] minecart at {} placed={} age={}", p.pos, placed, p.age);
            if (placed || p.age > TIMEOUT_TICKS) it.remove();
        }
    }

    private BlockPos predict(Minecraft mc, Projectile p) {
        Vec3 pos = p.position();
        Vec3 v = p.getDeltaMovement();
        for (int i = 0; i < 100; i++) {
            Vec3 prev = pos;
            pos = pos.add(v);
            boolean water = mc.level.getFluidState(BlockPos.containing(prev)).is(FluidTags.WATER);
            double drag = water ? 0.6 : 0.99;
            // как в ванили: сначала сопротивление, потом гравитация
            v = v.scale(drag).subtract(0, 0.05, 0);

            BlockHitResult hit = mc.level.clip(new ClipContext(
                    prev, pos,
                    ClipContext.Block.COLLIDER,
                    ClipContext.Fluid.NONE,
                    p));
            if (hit.getType() != HitResult.Type.MISS) {
                BlockPos base = hit.getBlockPos();
                BlockPos pref = base.relative(hit.getDirection());
                return mc.level.getBlockState(pref).canBeReplaced() ? pref : base.above();
            }
        }
        return null;
    }

    /** Кликает по target со стороны UP, держа нужный предмет в руке. */
    private boolean useItemOn(Minecraft mc, Item item, BlockPos target, Vec3 hitPoint) {
        int s = slot(mc, item);
        if (s < 0) {
            LOGGER.info("[AutoCart] {} not found in hotbar", item);
            return false;
        }

        int prev = mc.player.getInventory().getSelectedSlot();
        mc.player.getInventory().setSelectedSlot(s);
        mc.player.connection.send(new ServerboundSetCarriedItemPacket(s));

        BlockHitResult hit = new BlockHitResult(hitPoint, Direction.UP, target, false);
        InteractionResult r = mc.gameMode.useItemOn(mc.player, InteractionHand.MAIN_HAND, hit);
        LOGGER.info("[AutoCart] use {} on {} -> {}", item, target, r);

        mc.player.getInventory().setSelectedSlot(prev);
        mc.player.connection.send(new ServerboundSetCarriedItemPacket(prev));

        if (r.consumesAction()) {
            mc.player.swing(InteractionHand.MAIN_HAND);
            return true;
        }
        return false;
    }

    private int slot(Minecraft mc, Item item) {
        for (int i = 0; i < 9; i++) {
            if (mc.player.getInventory().getItem(i).is(item)) return i;
        }
        return -1;
    }
}
