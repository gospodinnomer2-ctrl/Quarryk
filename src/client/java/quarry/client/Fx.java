package quarry.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.ShapeRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.joml.Matrix4f;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/** Эффекты в мире: круги при прыжке, светящаяся лента-трейл, подсветка блока. Всё с проверкой глубины. */
public class Fx {
    private interface Emit {
        void run(VertexConsumer vc, Matrix4f m);
    }

    private record Item(double dist, Emit e) {
    }

    private record Flash(LivingEntity e, long at, boolean wasGlowing) {
    }

    private static final List<Flash> FLASHES = new ArrayList<>();
    private static final List<double[]> KILLS = new ArrayList<>();
    // Собственные частицы Quarry: x/y/z, скорость x/y/z, время создания, вариант цвета.
    private static final List<double[]> HIT_PARTICLES = new ArrayList<>();
    private static final List<double[]> LANDINGS = new ArrayList<>();
    private static final List<double[]> FOOTSTEPS = new ArrayList<>();
    private static final List<double[]> FIREFLIES = new ArrayList<>();
    private static long lastFootstepAt, lastFireflyAt;
    private static LivingEntity tracked;
    private static double kx, ky, kz, kh = 1.8;
    public static int kills = 0;
    private static final List<Item> ITEMS = new ArrayList<>();
    private static final ArrayDeque<double[]> TRAIL = new ArrayDeque<>();
    private static final List<double[]> CIRCLES = new ArrayList<>();
    private static double RX, RZ, UX, UY, UZ;
    private static boolean wasGround = true;

    public static void init() {
        WorldRenderEvents.AFTER_ENTITIES.register(Fx::render);
    }

    public static int hsv(float h, float s, float v) {
        float hh = (h - (float) Math.floor(h)) * 6f;
        int i = (int) Math.floor(hh);
        float f = hh - i;
        float p = v * (1 - s), q = v * (1 - f * s), t = v * (1 - (1 - f) * s);
        float r, g, b;
        switch (i % 6) {
            case 0:
                r = v; g = t; b = p;
                break;
            case 1:
                r = q; g = v; b = p;
                break;
            case 2:
                r = p; g = v; b = t;
                break;
            case 3:
                r = p; g = q; b = v;
                break;
            case 4:
                r = t; g = p; b = v;
                break;
            default:
                r = v; g = p; b = q;
                break;
        }
        return 0xFF000000 | ((int) (r * 255) << 16) | ((int) (g * 255) << 8) | (int) (b * 255);
    }

    /** Следим за целью: если она умерла вскоре после вашего удара, это килл. */
    public static void killTick(Minecraft mc) {
        if (mc.level == null || mc.player == null) {
            tracked = null;
            return;
        }
        if (tracked != null) {
            if (!tracked.isAlive()) {
                if (System.currentTimeMillis() - Combat.hitMs() < 3500) kill(mc);
                tracked = null;
            } else {
                kx = tracked.getX();
                ky = tracked.getY();
                kz = tracked.getZ();
                kh = tracked.getBbHeight();
            }
        }
        LivingEntity t = Combat.target;
        if (t != null && t.isAlive()) tracked = t;
    }

    private static void kill(Minecraft mc) {
        kills++;
        if (!Config.get("killfx")) return;
        // Все стили используют собственную геометрическую анимацию Quarry — без ванильных частиц.
        KILLS.add(new double[]{kx, ky + kh * 0.5, kz, System.currentTimeMillis()});
        if (KILLS.size() > 4) KILLS.remove(0);
        if (Config.setting("killfx", "sound") == 1) {
            mc.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.LIGHTNING_BOLT_THUNDER, 1.7f, 0.5f));
        }
    }

    /** Вспышка цвета на цели в момент вашего удара. */
    public static void hitFlash(LivingEntity e) {
        if (!Config.get("hitcolor")) return;
        boolean alreadyTracked = FLASHES.stream().anyMatch(f -> f.e() == e);
        if (!alreadyTracked) {
            FLASHES.add(new Flash(e, System.currentTimeMillis(), e.isCurrentlyGlowing()));
            e.setGlowingTag(true);
        }
        if (FLASHES.size() > 6) {
            Flash removed = FLASHES.remove(0);
            if (removed.e().isAlive()) removed.e().setGlowingTag(removed.wasGlowing());
        }
    }

    /** Запускает собственные геометрические частицы Quarry — без ParticleTypes Minecraft. */
    public static void hitParticles(LivingEntity entity, Minecraft mc) {
        if (!Config.get("hit_fx") || entity == null || mc.level == null) return;
        int amount = Config.setting("hit_fx", "count");
        for (int i = 0; i < amount; i++) {
            double angle = mc.level.getRandom().nextDouble() * Math.PI * 2.0;
            double speed = 0.45 + mc.level.getRandom().nextDouble() * 1.05;
            double vx = Math.cos(angle) * speed;
            double vz = Math.sin(angle) * speed;
            double vy = 0.25 + mc.level.getRandom().nextDouble() * 0.9;
            double x = entity.getX() + (mc.level.getRandom().nextDouble() - 0.5) * entity.getBbWidth() * 0.8;
            double y = entity.getY() + 0.25 + mc.level.getRandom().nextDouble() * entity.getBbHeight() * 0.7;
            double z = entity.getZ() + (mc.level.getRandom().nextDouble() - 0.5) * entity.getBbWidth() * 0.8;
            HIT_PARTICLES.add(new double[]{x, y, z, vx, vy, vz, System.currentTimeMillis(), i});
        }
        while (HIT_PARTICLES.size() > 72) HIT_PARTICLES.remove(0);
    }

    /** Цвет эффекта: 0 — цвета темы с переливом, 1 — радуга. */
    private static int mix(int mode, double u, double time) {
        if (mode == 1) return hsv((float) (u + time * 0.15), 0.6f, 1f);
        return Ui.lerp(Config.accent(), Config.accent2(), (float) (0.5 + 0.5 * Math.sin(u * 12.566 + time * 2.0)));
    }

    public static void tick(Minecraft mc) {
        LocalPlayer p = mc.player;
        if (p == null || mc.level == null) {
            TRAIL.clear();
            CIRCLES.clear();
            LANDINGS.clear(); FOOTSTEPS.clear(); FIREFLIES.clear();
            return;
        }
        boolean ground = p.onGround();
        long now = System.currentTimeMillis();
        if (Config.get("landingpulse") && !wasGround && ground) { LANDINGS.add(new double[]{p.getX(), p.getY() + 0.035, p.getZ(), now}); if (LANDINGS.size() > 8) LANDINGS.remove(0); }
        if (Config.get("footsteps") && ground && p.getDeltaMovement().horizontalDistanceSqr() > 0.0025 && now - lastFootstepAt > 180) { FOOTSTEPS.add(new double[]{p.getX(), p.getY() + 0.035, p.getZ(), now}); lastFootstepAt = now; if (FOOTSTEPS.size() > 18) FOOTSTEPS.remove(0); }
        if (Config.get("fireflies") && now - lastFireflyAt > 420) { double a = mc.level.random.nextDouble() * Math.PI * 2.0; double radius = 0.7 + mc.level.random.nextDouble() * 2.2; FIREFLIES.add(new double[]{p.getX() + Math.cos(a) * radius, p.getY() + 0.5 + mc.level.random.nextDouble() * 1.7, p.getZ() + Math.sin(a) * radius, now, mc.level.random.nextDouble() * Math.PI * 2.0}); lastFireflyAt = now; if (FIREFLIES.size() > 24) FIREFLIES.remove(0); }
        if (Config.get("jumpcircles") && wasGround && !ground && p.getDeltaMovement().y > 0.2 && !p.isInWater()) {
            CIRCLES.add(new double[]{p.getX(), p.getY() + 0.03, p.getZ(), System.currentTimeMillis()});
            if (CIRCLES.size() > 8) CIRCLES.remove(0);
        }
        wasGround = ground;

        if (Config.get("trail") && Config.setting("trail", "type") >= 0) {
            double[] last = TRAIL.peekLast();
            boolean moved = last == null || (p.getX() - last[0]) * (p.getX() - last[0]) + (p.getY() - last[1]) * (p.getY() - last[1])
                    + (p.getZ() - last[2]) * (p.getZ() - last[2]) > 0.0004;
            if (moved) TRAIL.addLast(new double[]{p.getX(), p.getY(), p.getZ()});
            else if (!TRAIL.isEmpty()) TRAIL.pollFirst();
            int max = Config.setting("trail", "length");
            while (TRAIL.size() > max) TRAIL.pollFirst();
        } else {
            TRAIL.clear();
        }
    }

    private static void render(WorldRenderContext ctx) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return;
        MultiBufferSource consumers = ctx.consumers();
        PoseStack ps = ctx.matrixStack();
        if (consumers == null || ps == null) return;

        boolean circles = !CIRCLES.isEmpty() && Config.get("jumpcircles");
        boolean ribbon = Config.get("trail") && Config.setting("trail", "type") >= 0 && !TRAIL.isEmpty()
                && !mc.options.getCameraType().isFirstPerson();
        BlockHitResult bhr = mc.hitResult instanceof BlockHitResult b && b.getType() == HitResult.Type.BLOCK ? b : null;
        boolean outline = bhr != null && Config.get("blockoutline");
        boolean flashes = !FLASHES.isEmpty() && Config.get("hitcolor");
        boolean bursts = !KILLS.isEmpty() && Config.get("killfx");
        boolean hitParticles = !HIT_PARTICLES.isEmpty() && Config.get("hit_fx");
        boolean landingPulses = !LANDINGS.isEmpty() && Config.get("landingpulse");
        boolean footsteps = !FOOTSTEPS.isEmpty() && Config.get("footsteps");
        boolean fireflies = !FIREFLIES.isEmpty() && Config.get("fireflies");
        if (!circles && !ribbon && !outline && !flashes && !bursts && !hitParticles && !landingPulses && !footsteps && !fireflies) return;

        Vec3 cam = ctx.camera().getPosition();
        float pt = mc.getDeltaTracker().getGameTimeDeltaPartialTick(false);
        double time = (System.currentTimeMillis() % 1_000_000L) / 1000.0;

        // «вправо» и «вверх» камеры: светящиеся кружки всегда повёрнуты к игроку
        double yaw = Math.toRadians(ctx.camera().getYRot()), pitch = Math.toRadians(ctx.camera().getXRot());
        double lx = -Math.sin(yaw) * Math.cos(pitch), ly = -Math.sin(pitch), lz = Math.cos(yaw) * Math.cos(pitch);
        RX = -Math.cos(yaw);
        RZ = -Math.sin(yaw);
        UX = -RZ * ly;
        UY = RZ * lx - RX * lz;
        UZ = RX * ly;

        ITEMS.clear();
        if (circles) {
            int mode = Config.setting("jumpcircles", "color");
            double size = Config.setting("jumpcircles", "size") / 10.0;
            long now = System.currentTimeMillis();
            Iterator<double[]> it = CIRCLES.iterator();
            while (it.hasNext()) {
                double[] c = it.next();
                float age = (now - (long) c[3]) / 1000f;
                if (age > 1.0f) {
                    it.remove();
                    continue;
                }
                float e = 1f - (1f - age) * (1f - age) * (1f - age);
                float alpha = (float) Math.pow(1f - age, 1.4) * 0.9f;
                double rad = 0.3 + size * 0.75 * e;
                circle(c[0] - cam.x, c[1] - cam.y, c[2] - cam.z, rad, 0.06 + 0.05 * (1f - age), alpha, mode, time);
                circle(c[0] - cam.x, c[1] - cam.y, c[2] - cam.z, rad * 0.62, 0.04, alpha * 0.6f, mode, time + 0.5);
            }
        }
        if (ribbon) ribbon(mc, cam, pt, time);
        if (landingPulses || footsteps) {
            long now = System.currentTimeMillis();
            if (landingPulses) {
                Iterator<double[]> it = LANDINGS.iterator();
                while (it.hasNext()) {
                    double[] r = it.next(); float age = (now - (long) r[3]) / 1000f;
                    if (age > 0.85f) { it.remove(); continue; }
                    float fade = 1f - age / 0.85f;
                    circle(r[0] - cam.x, r[1] - cam.y, r[2] - cam.z, 0.2 + age * 1.8, 0.035, fade * 0.8f, 0, time);
                    circle(r[0] - cam.x, r[1] - cam.y, r[2] - cam.z, 0.12 + age * 1.25, 0.025, fade * 0.45f, 1, time);
                }
            }
            if (footsteps) {
                Iterator<double[]> it = FOOTSTEPS.iterator();
                while (it.hasNext()) {
                    double[] r = it.next(); float age = (now - (long) r[3]) / 1000f;
                    if (age > 0.55f) { it.remove(); continue; }
                    float fade = 1f - age / 0.55f;
                    disc(r[0] - cam.x, r[1] - cam.y, r[2] - cam.z, 0.07 + age * 0.08, Config.accent(), fade * 0.55f);
                }
            }
        }
        if (fireflies) {
            long now = System.currentTimeMillis();
            Iterator<double[]> it = FIREFLIES.iterator();
            while (it.hasNext()) {
                double[] f = it.next(); double age = (now - (long) f[3]) / 1000.0;
                if (age > 7.5) { it.remove(); continue; }
                double bob = Math.sin(age * 2.2 + f[4]) * 0.16;
                float pulse = (float) (0.45 + 0.35 * (0.5 + 0.5 * Math.sin(age * 4.0 + f[4])));
                double x = f[0] - cam.x, y = f[1] + bob - cam.y, z = f[2] - cam.z;
                int color = hsv((float) (0.48 + 0.08 * Math.sin(f[4])), 0.55f, 1f);
                disc(x, y, z, 0.12, color, pulse * 0.22f);
                disc(x, y, z, 0.045, 0xFFDDFBFF, pulse);
            }
        }
        if (bursts) {
            int bm = Config.setting("killfx", "color");
            int killStyle = Config.setting("killfx", "style");
            long nowK = System.currentTimeMillis();
            Iterator<double[]> ki = KILLS.iterator();
            while (ki.hasNext()) {
                double[] k = ki.next();
                float age = (nowK - (long) k[3]) / 1000f;
                if (age > 1.1f) {
                    ki.remove();
                    continue;
                }
                double bx = k[0] - cam.x, by = k[1] - cam.y, bz = k[2] - cam.z;
                int kc = mix(bm, 0.0, time);
                if (killStyle == 1) {
                    // Halo — две концентрические волны и яркое ядро.
                    circle(bx, by - 0.9, bz, 0.35 + 1.85 * age, 0.055, (1f - age) * 0.95f, bm, time);
                    circle(bx, by - 0.9, bz, 0.2 + 1.35 * age, 0.025, (1f - age) * 0.65f, bm, time + 0.4);
                    disc(bx, by, bz, 0.18 + 0.22 * (1f - age), kc, (1f - age) * 0.65f);
                } else {
                    disc(bx, by, bz, 0.25 + 0.5 * (1f - age), kc, (1f - age) * 0.8f);
                    circle(bx, by - 0.9, bz, 0.3 + 1.6 * age, 0.07, (1f - age) * 0.9f, bm, time);
                    for (int i = 0; i < 22; i++) {
                        double ang = i * 2.399963, sp = 1.1 + (i % 5) * 0.35, vy = 1.5 + (i % 3) * 0.5;
                        double sx = bx + Math.cos(ang) * sp * age * 0.9;
                        double sy = by + vy * age - 2.2 * age * age;
                        double sz = bz + Math.sin(ang) * sp * age * 0.9;
                        int shardColor = mix(bm, i / 22.0, time);
                        if (killStyle == 2) diamond(sx, sy, sz, 0.09 * (1f - age) + 0.025, shardColor, (1f - age) * 0.9f, time + i);
                        else disc(sx, sy, sz, 0.05 * (1f - age) + 0.02, shardColor, (1f - age) * 0.9f);
                    }
                }
            }
        }
        if (hitParticles) {
            long now = System.currentTimeMillis();
            int colorMode = Config.setting("hit_fx", "type");
            Iterator<double[]> hi = HIT_PARTICLES.iterator();
            while (hi.hasNext()) {
                double[] h = hi.next();
                double age = (now - (long) h[6]) / 1000.0;
                if (age >= 0.78) { hi.remove(); continue; }
                double fade = 1.0 - age / 0.78;
                double px = h[0] + h[3] * age - cam.x;
                double py = h[1] + h[4] * age - 1.15 * age * age - cam.y;
                double pz = h[2] + h[5] * age - cam.z;
                int color = colorMode == 3
                        ? hsv((float) (h[7] / 12.0 + time * 0.2), 0.78f, 1f)
                        : Ui.lerp(Config.accent(), Config.accent2(), (float) ((h[7] % 6) / 5.0));
                double size = (0.045 + 0.018 * (h[7] % 3)) * (0.55 + fade * 0.65);
                float alpha = (float) fade;
                // Каждый пункт Style имеет отдельную геометрию, а не только другой цвет.
                switch (colorMode) {
                    case 0 -> { // Quarry Shards — острые ромбовидные осколки
                        diamond(px, py, pz, size * 2.0, color, alpha * 0.95f, time + h[7]);
                        diamond(px, py, pz, size * 0.8, 0xFFFFFFFF, alpha * 0.65f, time + h[7] + 0.7);
                    }
                    case 1 -> { // Quarry Sparks — вытянутые искры по направлению движения
                        streak(px, py, pz, h[3], h[4], h[5], size * 5.0, size * 0.48, color, alpha);
                        disc(px, py, pz, size * 0.45, 0xFFFFFFFF, alpha * 0.75f);
                    }
                    case 2 -> { // Quarry Orbs — мягкие шарики с ярким ядром
                        disc(px, py, pz, size * 2.7, color, alpha * 0.22f);
                        disc(px, py, pz, size * 1.25, color, alpha * 0.78f);
                        disc(px, py, pz, size * 0.42, 0xFFFFFFFF, alpha);
                    }
                    default -> { // Rainbow — цветные ромбы с мягким ореолом
                        disc(px, py, pz, size * 2.2, color, alpha * 0.18f);
                        diamond(px, py, pz, size * 1.6, color, alpha, time + h[7]);
                    }
                }
            }
        }

        if (flashes) {
            long now = System.currentTimeMillis();
            int dur = Config.setting("hitcolor", "duration");
            float strength = Config.setting("hitcolor", "strength") / 100f;
            int cm = Config.setting("hitcolor", "color");
            Iterator<Flash> fi = FLASHES.iterator();
            while (fi.hasNext()) {
                Flash f = fi.next();
                float age = (now - f.at()) / (float) dur;
                LivingEntity le = f.e();
                if (age >= 1f || !le.isAlive() || !Config.get("hitcolor")) {
                    if (le.isAlive()) le.setGlowingTag(f.wasGlowing());
                    fi.remove();
                    continue;
                }
            }
        }

        if (outline) {
            BlockPos pos = bhr.getBlockPos();
            BlockState st = mc.level.getBlockState(pos);
            VoxelShape shape = st.getShape(mc.level, pos);
            if (!shape.isEmpty()) {
                AABB box = shape.bounds().move(pos).inflate(0.004);
                int col = mix(Config.setting("blockoutline", "color"), 0.0, time);
                float r = ((col >> 16) & 255) / 255f, g = ((col >> 8) & 255) / 255f, bl = (col & 255) / 255f;
                VertexConsumer lv = consumers.getBuffer(RenderType.lines());
                ps.pushPose();
                ps.translate(-cam.x, -cam.y, -cam.z);
                ShapeRenderer.renderLineBox(ps, lv, box, r, g, bl, 1f);
                ShapeRenderer.renderLineBox(ps, lv, box.inflate(0.003), r, g, bl, 0.5f);
                ps.popPose();
                if (Config.setting("blockoutline", "fill") == 1) {
                    int a = (int) ((0.12 + 0.05 * Math.sin(time * 3.0)) * 255);
                    fillBox(box.move(-cam.x, -cam.y, -cam.z), col, a);
                }
            }
        }

        if (ITEMS.isEmpty()) return;
        // дальние элементы рисуем первыми, чтобы ближние не обрезали их прозрачные края
        ITEMS.sort((x, y) -> Double.compare(y.dist(), x.dist()));
        ps.pushPose();
        Matrix4f m = ps.last().pose();
        VertexConsumer gv = consumers.getBuffer(RenderType.lightning());
        for (Item it : ITEMS) it.e().run(gv, m);
        ps.popPose();
        ITEMS.clear();
    }

    // ───────────────────────── лента-трейл ─────────────────────────

    private static void ribbon(Minecraft mc, Vec3 cam, float pt, double time) {
        int mode = Config.setting("trail", "type") == 1 ? 1 : 0;
        List<double[]> pts = new ArrayList<>(TRAIL);
        pts.add(new double[]{Mth.lerp(pt, mc.player.xo, mc.player.getX()), Mth.lerp(pt, mc.player.yo, mc.player.getY()),
                Mth.lerp(pt, mc.player.zo, mc.player.getZ())});
        int n = pts.size() - 1;
        if (n < 1) return;
        int steps = 3;
        for (int i = 0; i < n; i++) {
            double[] a = pts.get(i), b = pts.get(i + 1);
            for (int s = 0; s < steps; s++) {
                double u = s / (double) steps;
                double f = 1.0 - (i + u + 1.0) / n;   // 0 у головы, 1 у хвоста
                f = Math.max(0, Math.min(1, f));
                double x = a[0] + (b[0] - a[0]) * u - cam.x;
                double y = a[1] + (b[1] - a[1]) * u + 0.12 - cam.y;
                double z = a[2] + (b[2] - a[2]) * u - cam.z;
                int col = mode == 1 ? hsv((float) (f * 0.8 + time * 0.12), 0.62f, 1f)
                        : Ui.lerp(Config.accent(), Config.accent2(), (float) f);
                disc(x, y, z, 0.17 - 0.14 * f, col, (float) (Math.pow(1.0 - f, 1.1) * 0.8));
            }
        }
    }

    // ───────────────────────── примитивы ─────────────────────────

    private static void v(VertexConsumer vc, Matrix4f m, double x, double y, double z, int rgb, int a) {
        vc.addVertex(m, (float) x, (float) y, (float) z).setColor((rgb >> 16) & 255, (rgb >> 8) & 255, rgb & 255, a);
    }

    /** Четырёхугольник с цветом и прозрачностью в каждой вершине, рисуется с обеих сторон. */
    private static void quad(VertexConsumer vc, Matrix4f m,
                             double x0, double y0, double z0, double x1, double y1, double z1,
                             double x2, double y2, double z2, double x3, double y3, double z3,
                             int c0, int c1, int c2, int c3, int a0, int a1, int a2, int a3) {
        v(vc, m, x0, y0, z0, c0, a0);
        v(vc, m, x1, y1, z1, c1, a1);
        v(vc, m, x2, y2, z2, c2, a2);
        v(vc, m, x3, y3, z3, c3, a3);
        v(vc, m, x3, y3, z3, c3, a3);
        v(vc, m, x2, y2, z2, c2, a2);
        v(vc, m, x1, y1, z1, c1, a1);
        v(vc, m, x0, y0, z0, c0, a0);
    }

    /** Ромбовидный осколок в плоскости камеры. */
    private static void diamond(double x, double y, double z, double size, int rgb, float alpha, double rotation) {
        if (alpha < 0.004f || size <= 0) return;
        final int a = Math.round(Math.min(1f, alpha) * 255f);
        final double cs = Math.cos(rotation), sn = Math.sin(rotation);
        ITEMS.add(new Item(x * x + y * y + z * z, (vc, m) -> {
            double rx = RX * cs + UX * sn, rz = RZ * cs + UZ * sn;
            double ux = UX * cs - RX * sn, uy = UY * cs, uz = UZ * cs - RZ * sn;
            double x0 = x + rx * size, y0 = y + uy * size, z0 = z + rz * size;
            double x1 = x + ux * size * 0.62, y1 = y + UY * size * 0.62, z1 = z + uz * size * 0.62;
            double x2 = x - rx * size, y2 = y - uy * size, z2 = z - rz * size;
            double x3 = x - ux * size * 0.62, y3 = y - UY * size * 0.62, z3 = z - uz * size * 0.62;
            quad(vc, m, x0,y0,z0, x1,y1,z1, x2,y2,z2, x3,y3,z3,
                    rgb,rgb,rgb,rgb, a,a,a,a);
        }));
    }

    /** Узкая световая полоска, ориентированная по скорости частицы. */
    private static void streak(double x, double y, double z, double vx, double vy, double vz,
                               double length, double width, int rgb, float alpha) {
        if (alpha < 0.004f || length <= 0) return;
        final int a = Math.round(Math.min(1f, alpha) * 255f);
        double dx = vx * RX + vz * RZ, dy = vx * UX + vy * UY + vz * UZ;
        double n = Math.sqrt(dx * dx + dy * dy);
        if (n < 0.001) { dx = 1; dy = 0; n = 1; }
        dx /= n; dy /= n;
        final double px = -dy * width, py = dx * width;
        final double ex = dx * length, ey = dy * length;
        ITEMS.add(new Item(x * x + y * y + z * z, (vc, m) -> quad(vc, m,
                x - ex - px, y - ey - py, z,
                x + ex - px, y + ey - py, z,
                x + ex + px, y + ey + py, z,
                x - ex + px, y - ey + py, z,
                rgb,rgb,rgb,rgb, 0,a,a,0)));
    }

    /** Мягкий светящийся кружок, повёрнутый к камере. */
    private static void disc(double x, double y, double z, double rad, int rgb, float alpha) {
        if (alpha < 0.004f || rad <= 0) return;
        final int a = Math.round(Math.min(1f, alpha) * 255f);
        ITEMS.add(new Item(x * x + y * y + z * z, (vc, m) -> {
            double[] px = new double[8], py = new double[8], pz = new double[8];
            for (int k = 0; k < 8; k++) {
                double ang = k * Math.PI / 4.0, cs = Math.cos(ang) * rad, sn = Math.sin(ang) * rad;
                px[k] = x + RX * cs + UX * sn;
                py[k] = y + UY * sn;
                pz[k] = z + RZ * cs + UZ * sn;
            }
            for (int i = 0; i < 4; i++) {
                int i0 = 2 * i, i1 = 2 * i + 1, i2 = (2 * i + 2) % 8;
                quad(vc, m, x, y, z, px[i0], py[i0], pz[i0], px[i1], py[i1], pz[i1], px[i2], py[i2], pz[i2],
                        rgb, rgb, rgb, rgb, a, 0, 0, 0);
            }
        }));
    }

    /** Плоское светящееся кольцо на земле, цвет плавно меняется по кругу. */
    private static void circle(double x, double y, double z, double rad, double half, float alpha, int mode, double time) {
        if (alpha < 0.004f) return;
        final int a = Math.round(Math.min(1f, alpha) * 255f);
        ITEMS.add(new Item(x * x + y * y + z * z, (vc, m) -> {
            int n = 56;
            for (int k = 0; k < n; k++) {
                double u0 = k / (double) n, u1 = (k + 1) / (double) n;
                double a0 = u0 * 2 * Math.PI, a1 = u1 * 2 * Math.PI;
                double c0 = Math.cos(a0), s0 = Math.sin(a0), c1 = Math.cos(a1), s1 = Math.sin(a1);
                int k0 = mix(mode, u0, time), k1 = mix(mode, u1, time);
                double ri = rad - half, ro = rad + half;
                quad(vc, m, x + c0 * ri, y, z + s0 * ri, x + c0 * rad, y, z + s0 * rad,
                        x + c1 * rad, y, z + s1 * rad, x + c1 * ri, y, z + s1 * ri, k0, k0, k1, k1, 0, a, a, 0);
                quad(vc, m, x + c0 * rad, y, z + s0 * rad, x + c0 * ro, y, z + s0 * ro,
                        x + c1 * ro, y, z + s1 * ro, x + c1 * rad, y, z + s1 * rad, k0, k0, k1, k1, a, 0, 0, a);
                double vh = half * 1.4;
                quad(vc, m, x + c0 * rad, y, z + s0 * rad, x + c0 * rad, y + vh, z + s0 * rad,
                        x + c1 * rad, y + vh, z + s1 * rad, x + c1 * rad, y, z + s1 * rad, k0, k0, k1, k1, a, 0, 0, a);
            }
        }));
    }

    /** Полупрозрачная заливка граней блока. */
    private static void fillBox(AABB b, int rgb, int a) {
        double cx = (b.minX + b.maxX) / 2, cy = (b.minY + b.maxY) / 2, cz = (b.minZ + b.maxZ) / 2;
        ITEMS.add(new Item(cx * cx + cy * cy + cz * cz, (vc, m) -> {
            double x0 = b.minX, y0 = b.minY, z0 = b.minZ, x1 = b.maxX, y1 = b.maxY, z1 = b.maxZ;
            quad(vc, m, x0, y0, z0, x1, y0, z0, x1, y0, z1, x0, y0, z1, rgb, rgb, rgb, rgb, a, a, a, a);
            quad(vc, m, x0, y1, z0, x1, y1, z0, x1, y1, z1, x0, y1, z1, rgb, rgb, rgb, rgb, a, a, a, a);
            quad(vc, m, x0, y0, z0, x1, y0, z0, x1, y1, z0, x0, y1, z0, rgb, rgb, rgb, rgb, a, a, a, a);
            quad(vc, m, x0, y0, z1, x1, y0, z1, x1, y1, z1, x0, y1, z1, rgb, rgb, rgb, rgb, a, a, a, a);
            quad(vc, m, x0, y0, z0, x0, y0, z1, x0, y1, z1, x0, y1, z0, rgb, rgb, rgb, rgb, a, a, a, a);
            quad(vc, m, x1, y0, z0, x1, y0, z1, x1, y1, z1, x1, y1, z0, rgb, rgb, rgb, rgb, a, a, a, a);
        }));
    }
}
