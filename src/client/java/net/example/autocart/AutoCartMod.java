package net.example.autocart;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.protocol.game.ServerboundSetCarriedItemPacket;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Set;

public class AutoCartMod implements ClientModInitializer {
    private static final int CART_DELAY = 2;

    private static final int AIM_IN = 0;
    private static final int RAIL = 1;
    private static final int CART_WAIT = 2;
    private static final int AIM_OUT = 3;

    private final Set<Integer> seen = new HashSet<>();
    private final List<Job> jobs = new ArrayList<>();
    private Object lastLevel = null;

    private static class Job {
        final BlockPos pos;
        final boolean aimed;
        final int aimTicks;
        final int prevSlot;
        int phase;
        int t = 0;
        float startYaw, startPitch;
        float targetYaw, targetPitch;
        float origYaw, origPitch;

        Job(BlockPos pos, boolean aimed, int aimTicks, int prevSlot, int phase) {
            this.pos = pos;
            this.aimed = aimed;
            this.aimTicks = aimTicks;
            this.prevSlot = prevSlot;
            this.phase = phase;
        }
    }

    @Override
    public void onInitializeClient() {
        AutoCartConfig.load();
        ClientTickEvents.END_CLIENT_TICK.register(this::tick);
    }

    private void tick(Minecraft mc) {
        if (!AutoCartConfig.enabled) return;
        if (mc.player == null || mc.level == null || mc.gameMode == null) return;

        // При смене мира сбрасываем состояние
        if (mc.level != lastLevel) {
            seen.clear();
            jobs.clear();
            lastLevel = mc.level;
        }

        Set<Integer> liveArrows = new HashSet<>();

        // 1. Для каждой своей стрелы в полёте предсказываем точку приземления
        for (Entity e : mc.level.entitiesForRendering()) {
            if (!(e instanceof Projectile p)) continue;
            if (e.getType() != EntityType.ARROW) continue;
            if (p.getOwner() != mc.player) continue;

            int id = p.getId();
            liveArrows.add(id);
            if (seen.contains(id)) continue;
            if (slot(mc, Items.RAIL) < 0 || slot(mc, Items.TNT_MINECART) < 0) continue;

            BlockPos pos = predict(mc, p);
            if (pos == null) {
                seen.add(id);
                continue;
            }

            double reach = AutoCartConfig.maxReach;
            if (mc.player.distanceToSqr(Vec3.atCenterOf(pos)) > reach * reach) {
                seen.add(id);
                continue;
            }

            // Всегда: не ставим сквозь блоки и не ставим сзади
            if (!visible(mc, pos)) {
                seen.add(id);
                continue;
            }

            int prevSlot = mc.player.getInventory().getSelectedSlot();

            if (AutoCartConfig.aim) {
                // Пока идёт поворот предыдущей установки, новые стрелы ждут
                if (aimBusy()) continue;

                Job j = new Job(pos, true, 21 - AutoCartConfig.aimSpeed, prevSlot, AIM_IN);
                j.startYaw = mc.player.getYRot();
                j.startPitch = mc.player.getXRot();
                j.origYaw = j.startYaw;
                j.origPitch = j.startPitch;
                float[] target = angles(mc, pos);
                j.targetYaw = target[0];
                j.targetPitch = target[1];
                jobs.add(j);
            } else {
                jobs.add(new Job(pos, false, 1, prevSlot, RAIL));
            }
            seen.add(id);
        }

        // Забываем стрелы, которых уже нет в мире
        seen.retainAll(liveArrows);

        // 2. Выполняем установки по шагам
        Iterator<Job> it = jobs.iterator();
        while (it.hasNext()) {
            Job j = it.next();

            if (j.phase == AIM_IN) {
                j.t++;
                float k = Math.min(1f, j.t / (float) j.aimTicks);
                float yaw = j.startYaw + Mth.wrapDegrees(j.targetYaw - j.startYaw) * k;
                float pitch = j.startPitch + (j.targetPitch - j.startPitch) * k;
                setView(mc, yaw, pitch);
                if (k < 1f) continue;
                setView(mc, j.targetYaw, j.targetPitch);
                j.phase = RAIL;
            }

            if (j.phase == RAIL) {
                boolean railed = useItemOn(mc, Items.RAIL, j.pos.below(),
                        Vec3.atCenterOf(j.pos.below()).add(0, 0.5, 0));
                if (!railed) {
                    finish(mc, j, it);
                    continue;
                }
                j.phase = CART_WAIT;
                j.t = 0;
                continue;
            }

            if (j.phase == CART_WAIT) {
                if (j.aimed) setView(mc, j.targetYaw, j.targetPitch);
                j.t++;
                if (j.t < CART_DELAY) continue;

                boolean placed = useItemOn(mc, Items.TNT_MINECART, j.pos, Vec3.atCenterOf(j.pos));
                if (placed && j.aimed) {
                    j.phase = AIM_OUT;
                    j.t = 0;
                    j.startYaw = j.targetYaw;
                    j.startPitch = j.targetPitch;
                } else if (placed || j.t > AutoCartConfig.timeoutTicks) {
                    finish(mc, j, it);
                }
                continue;
            }

            if (j.phase == AIM_OUT) {
                j.t++;
                float k = Math.min(1f, j.t / (float) j.aimTicks);
                float yaw = j.startYaw + Mth.wrapDegrees(j.origYaw - j.startYaw) * k;
                float pitch = j.startPitch + (j.origPitch - j.startPitch) * k;
                setView(mc, yaw, pitch);
                if (k >= 1f) finish(mc, j, it);
            }
        }
    }

    private boolean aimBusy() {
        for (Job j : jobs) {
            if (j.aimed) return true;
        }
        return false;
    }

    /** Завершает задачу: возвращает камеру и подсветку хотбара на прежние места. */
    private void finish(Minecraft mc, Job j, Iterator<Job> it) {
        if (j.aimed) setView(mc, j.origYaw, j.origPitch);
        if (j.prevSlot >= 0) {
            mc.player.getInventory().setSelectedSlot(j.prevSlot);
            mc.player.connection.send(new ServerboundSetCarriedItemPacket(j.prevSlot));
        }
        it.remove();
    }

    private static void setView(Minecraft mc, float yaw, float pitch) {
        mc.player.setYRot(yaw);
        mc.player.setXRot(pitch);
    }

    private static Vec3 aimPoint(BlockPos pos) {
        return new Vec3(pos.getX() + 0.5, pos.getY() + 0.1, pos.getZ() + 0.5);
    }

    /** Возвращает {yaw, pitch}, которые смотрят на точку установки. */
    private static float[] angles(Minecraft mc, BlockPos pos) {
        Vec3 eye = mc.player.getEyePosition();
        Vec3 target = aimPoint(pos);
        double dx = target.x - eye.x;
        double dy = target.y - eye.y;
        double dz = target.z - eye.z;
        double horiz = Math.sqrt(dx * dx + dz * dz);
        float yaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
        float pitch = (float) -Math.toDegrees(Math.atan2(dy, horiz));
        return new float[]{yaw, pitch};
    }

    /** Точка видна, если она впереди игрока и между глазами и ней нет блоков. */
    private static boolean visible(Minecraft mc, BlockPos pos) {
        Vec3 eye = mc.player.getEyePosition();
        Vec3 target = aimPoint(pos);
        Vec3 look = mc.player.getViewVector(1.0F);
        if (target.subtract(eye).dot(look) <= 0) return false;

        BlockHitResult hit = mc.level.clip(new ClipContext(
                eye, target,
                ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE,
                mc.player));
        if (hit.getType() == HitResult.Type.MISS) return true;
        return hit.getBlockPos().equals(pos) || hit.getBlockPos().equals(pos.below());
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

    /**
     * Выбирает слот с предметом (он виден в хотбаре) и кликает по target.
     * Слот не возвращается здесь: это делает finish() в конце установки.
     */
    private boolean useItemOn(Minecraft mc, Item item, BlockPos target, Vec3 hitPoint) {
        int s = slot(mc, item);
        if (s < 0) return false;

        mc.player.getInventory().setSelectedSlot(s);
        mc.player.connection.send(new ServerboundSetCarriedItemPacket(s));

        BlockHitResult hit = new BlockHitResult(hitPoint, Direction.UP, target, false);
        InteractionResult r = mc.gameMode.useItemOn(mc.player, InteractionHand.MAIN_HAND, hit);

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
