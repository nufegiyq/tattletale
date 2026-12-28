package tattletale;
import java.util.*;
import org.bukkit.*;
import org.bukkit.entity.*;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;
import org.bukkit.util.Transformation;
import org.joml.*;
import java.lang.Math;

/** What Java players see: small pieces riding one invisible anchor that follows the real, invisible zombie. */
public class Body {
    /** Every piece carries this tag, so leftovers can be found again. */
    public static final String TAG = "tattletale_part";
    /** Tests only (-Dtattletale.trace=FILE): writes down every pose sent to players. */
    private static final java.io.PrintStream TRACE = open(System.getProperty("tattletale.trace"));
    private static java.io.PrintStream open(String f) { try { return f == null ? null : new java.io.PrintStream(new java.io.FileOutputStream(f), true); } catch (java.io.IOException e) { return null; } }
    private final Rig rig; private final Zombie mob; private final ItemDisplay anchor; private final Plugin plugin;
    private final Map<String, ItemDisplay> parts = new LinkedHashMap<>(); private final Set<UUID> viewers = new HashSet<>();
    private Location last, shown; private double stride = 90, move, body, headYaw, headPitch, mood, yell, swing = 1, fall, vx, vz; private int age, red; private boolean over, walking;

    public Body(Plugin plugin, Zombie mob, Rig rig) {
        this.plugin = plugin; this.mob = mob; this.rig = rig; age = new java.util.Random().nextInt(400) * 2 + (mob.getEntityId() & 1);
        last = mob.getLocation(); body = last.getYaw(); shown = flat(last);
        anchor = shown.getWorld().spawn(shown, ItemDisplay.class, d -> { base(d); d.setShadowRadius(rig.kind.equals("mama") ? .6f : .3f); d.setShadowStrength(1); });
        for (Rig.Bone b : rig.bones) if (b.solid()) {
            ItemDisplay part = shown.getWorld().spawn(shown, ItemDisplay.class, d -> { base(d); d.setItemStack(item(b.name(), false)); d.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.NONE); });
            parts.put(b.name(), part); anchor.addPassenger(part);
        }
        pose(0);
    }
    private ItemStack item(String n, boolean red) {
        ItemStack i = new ItemStack(Material.PAPER);
        i.editMeta(m -> { m.setItemModel(new NamespacedKey("tattletale", rig.kind + "_" + n)); if (red) { var c = m.getCustomModelDataComponent(); c.setColors(List.of(Color.fromRGB(255, 110, 100))); m.setCustomModelDataComponent(c); } });
        return i;
    }
    private void base(ItemDisplay d) { d.setVisibleByDefault(false); d.setPersistent(false); d.setTeleportDuration(2); d.setInterpolationDuration(2); d.setViewRange(.9f); d.addScoreboardTag(TAG); }
    private static Location flat(Location l) { l = l.clone(); l.setYaw(0); l.setPitch(0); return l; }
    private static double wrap(double d) { return ((d % 360) + 540) % 360 - 180; }

    public void show(Player p) { if (viewers.add(p.getUniqueId())) { p.showEntity(plugin, anchor); parts.values().forEach(d -> p.showEntity(plugin, d)); } }
    public void hide(Player p) { if (viewers.remove(p.getUniqueId())) { parts.values().forEach(d -> p.hideEntity(plugin, d)); p.hideEntity(plugin, anchor); } }
    public void remove() { over = true; parts.values().forEach(Entity::remove); parts.clear(); anchor.remove(); }
    public void punch() { swing = 0; }
    public void hurt() { if (red == 0) parts.forEach((n, d) -> d.setItemStack(item(n, true))); red = 10; }
    /** Beaten: topples over whole and is gone a second later. */
    public void topple() { hurt(); red = 100; over = true; }

    /** Returns false once the body is gone. */
    public boolean tick(boolean up, boolean loud) {
        age++;
        if (over) {
            if (parts.isEmpty()) return false;
            fall += .05; if (fall <= 1) { pose(2); return true; }
            if (fall < 1.1) return true;
            shown.getWorld().spawnParticle(Particle.POOF, shown.clone().add(0, .3, 0), rig.kind.equals("mama") ? 24 : 10, .5, .2, .5, .02); remove(); return false;
        }
        if (red > 0 && --red == 0) parts.forEach((n, d) -> d.setItemStack(item(n, false)));
        Location now = mob.getLocation(); double dx = now.getX() - last.getX(), dz = now.getZ() - last.getZ();
        // Up against someone they shuffle a hair back and forth. Only movement that gets somewhere counts as walking, or the legs would tremble.
        vx += (dx - vx) * .3; vz += (dz - vz) * .3; double speed = Math.hypot(vx, vz);
        walking = speed > (walking ? .018 : .03);
        move += ((walking ? Math.min(1, speed * 16) : 0) - move) * .35; if (move < .02) move = 0;
        stride += Math.min(speed * rig.walk, 50) * (move > 0 ? 1 : 0);
        mood = ease(mood, up); yell = ease(yell, loud); if (swing < 1) swing = Math.min(1, swing + .15);
        body = wrap(body + wrap(mob.getBodyYaw() - body) * .5);
        headYaw += (Math.clamp(wrap(now.getYaw() - body), -60, 60) - headYaw) * .4; headPitch += (Math.clamp(now.getPitch(), -40, 40) - headPitch) * .4;
        double ox = now.getX() - shown.getX(), oz = now.getZ() - shown.getZ(), off = Math.hypot(ox, oz); boolean moved = false;
        if (off > 2 || !now.getWorld().equals(shown.getWorld())) { shown = flat(now); moved = true; }
        else if (off > .001 && (walking || off > .15)) { shown.add(ox * .5, 0, oz * .5); moved = true; }
        if (now.getY() != shown.getY()) { shown.setY(now.getY()); moved = true; }
        if (moved) anchor.teleport(shown);
        last = now; if (TRACE != null) TRACE.println(Bukkit.getCurrentTick() + " anchor 2 " + shown.getX() + " " + shown.getY() + " " + shown.getZ() + " 1 " + move + " " + stride + " " + speed);
        boolean busy = move > 0 || swing < 1 || mood > 0 && mood < 1 || yell > 0;
        if (!viewers.isEmpty() && (busy || age % 4 == 0)) pose(busy ? 2 : 4);
        return true;
    }
    private static double ease(double a, boolean on) { a += ((on ? 1 : 0) - a) * .2; return a < .005 ? 0 : a > .995 ? 1 : a; }
    /** The pose each piece was last given. A piece that has not moved must not be told again: the game restarts the slide on every message but only renews
     *  its start and end when the pose changed, so the same pose twice plays the last move over again, and still legs jiggle. */
    private final Map<String, Rig.Pose> sent = new HashMap<>();
    private void pose(int ticks) {
        var p = rig.pose(new Rig.State(age / 20.0, stride, move, body, headYaw, headPitch, mood, yell, swing, Math.min(1, fall)));
        for (var e : parts.entrySet()) {
            Rig.Pose q = p.get(e.getKey()); if (q.equals(sent.put(e.getKey(), q))) continue;
            ItemDisplay d = e.getValue(); d.setInterpolationDuration(ticks); d.setInterpolationDelay(0); d.setTransformation(new Transformation(q.pos(), q.rot(), new Vector3f(1), new Quaternionf()));
            if (TRACE != null) TRACE.println(Bukkit.getCurrentTick() + " " + e.getKey() + " " + ticks + " " + q.pos().x + " " + q.pos().y + " " + q.pos().z + " " + q.rot().x + " " + q.rot().y + " " + q.rot().z + " " + q.rot().w);
        }
    }
}
