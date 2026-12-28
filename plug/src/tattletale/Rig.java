package tattletale;
import java.util.*;
import org.joml.*;
import java.lang.Math;

/** A skeleton: works out where each piece goes. Angles are written the way the model was drawn (front is -z) and turned round once. */
public class Rig {
    public record Bone(String name, String parent, Vector3f pivot, Vector3f rot, boolean solid) {}
    public record Pose(Vector3f pos, Quaternionf rot) {}
    /** Everything but t, stride and the angles runs from 0 to 1. mood: how far he is into sniffling, or she into chasing. yell: how far he is into calling. fall: toppling over at the end. */
    public record State(double t, double stride, double move, double bodyYaw, double headYaw, double headPitch, double mood, double yell, double swing, double fall) {}
    public final List<Bone> bones = new ArrayList<>(); private final Map<String, Bone> by = new HashMap<>();
    public final String kind; private final boolean mama;
    /** Degrees of leg swing per block walked. */
    public final double walk;

    public Rig(String kind, List<String> lines) {
        this.kind = kind; mama = kind.equals("mama"); walk = mama ? 220 : 480;
        for (String l : lines) {
            if (!l.startsWith(kind + " ")) continue;
            String[] a = l.trim().substring(kind.length() + 1).split(" ");
            float[] f = new float[7]; for (int i = 0; i < 7; i++) f[i] = Float.parseFloat(a[i + 2]);
            Bone b = new Bone(a[0], a[1], new Vector3f(f[0], f[1], f[2]), new Vector3f(f[3], f[4], f[5]), f[6] > 0); bones.add(b); by.put(b.name, b);
        }
        if (bones.isEmpty()) throw new IllegalStateException("No bones for " + kind);
    }
    private static double sin(double d) { return Math.sin(Math.toRadians(d)); }
    private static double cos(double d) { return Math.cos(Math.toRadians(d)); }
    private static double mix(double a, double b, double k) { return a + (b - a) * k; }
    private static double[] v(double... q) { return Arrays.copyOf(q, 6); }

    public Map<String, Pose> pose(State s) {
        Map<String, Pose> out = new LinkedHashMap<>(); double k = s.fall * s.fall;
        for (Bone b : bones) {
            Pose p = out.get(b.parent);
            if (p == null) { out.put(b.name, new Pose(new Vector3f(0, (float) (k * (mama ? .3 : .15)), 0), new Quaternionf().rotationY((float) -Math.toRadians(s.bodyYaw)).rotateZ((float) Math.toRadians(88 * k)))); continue; }
            double[] a = mama ? mama(b.name, s) : kid(b.name, s);
            // turn round to face +z: x and z change sign, angles about them too
            Quaternionf q = new Quaternionf().rotationZYX((float) -Math.toRadians(b.rot.z + a[2]), (float) Math.toRadians(b.rot.y + a[1]), (float) -Math.toRadians(b.rot.x + a[0]));
            Vector3f off = new Vector3f(b.pivot).sub(by.get(b.parent).pivot).add((float) a[3], (float) a[4], (float) a[5]).mul(-1 / 16f, 1 / 16f, -1 / 16f);
            out.put(b.name, new Pose(p.rot.transform(off).add(p.pos), new Quaternionf(p.rot).mul(q)));
        }
        return out;
    }
    /** Walks about, then wipes his eyes and sobs, then throws his head back and yells. */
    private static double[] kid(String n, State s) {
        double t = s.t, m = s.move, c = cos(s.stride) * m, w = sin(s.stride), sn = s.mood, ye = s.yell, sob = Math.max(0, sin(t * 210));
        return switch (n) {
            case "body" -> v(mix(mix(-4, -9 - sob * 4, sn), 3, ye), c * 3, cos(s.stride + 90) * m * 2, 0, Math.abs(w) * .3 * m, 0);
            case "head" -> v(mix(mix(4, -6, sn), 14, ye) - s.headPitch * .6, -s.headYaw * (1 - ye), mix(mix(-6, -9, sn), 4 + sin(t * 900) * 2, ye));
            case "jaw" -> v(mix(mix(-1, -3, sn), -14 - Math.abs(sin(t * 500)) * 3, ye));
            case "arm_r" -> v(mix(mix(14 - c * 14, 128 + sin(t * 240) * 9, sn), 30, ye), 0, mix(mix(6, -18, sn), 34, ye));
            case "fore_r" -> v(mix(mix(12, 34, sn), 30, ye));
            case "arm_l" -> v(12 + c * 10, 0, -14);
            case "fore_l" -> v(20);
            case "bear" -> v(c * 8 + sin(t * 540) * 10 * ye, 0, sin(t * 70) * 3);
            case "leg_l" -> v(2 + c * 28 + Math.max(0, sin(t * 540)) * 26 * ye, 0, 0, 0, Math.max(0, -w) * .5 * m, 0);      // stamps his foot while he yells
            case "leg_r" -> v(-2 - c * 28, 0, 0, 0, Math.max(0, w) * .5 * m, 0);
            case "shin_l" -> v(-3 - Math.max(0, -w) * 16 * m);
            case "shin_r" -> v(-3 - Math.max(0, w) * 16 * m);
            default -> v();
        };
    }
    /** Heavy steps, both arms out over the baby's head. The baby looks around, kicks, and waves when there is someone to chase. */
    private static double[] mama(String n, State s) {
        double t = s.t, m = s.move, c = cos(s.stride) * m, w = sin(s.stride), up = s.mood, hit = sin(s.swing * 180);
        return switch (n) {
            case "body" -> v(-4 - up * 3 + sin(t * 55) * 1.2, c * 4, cos(s.stride + 90) * m * 4, 0, Math.abs(w) * .5 * m, 0);
            case "head" -> v(2 - s.headPitch * .6, -s.headYaw, -3 + sin(t * 43) * 2);
            case "jaw" -> v(-1 - up * 4 - Math.abs(sin(t * 120)) * 3);
            case "arm_r" -> v(mix(22 - c * 10, 100 + sin(t * 85) * 4 + hit * 38, up), 0, 14);
            case "fore_r", "fore_l" -> v(8);
            case "arm_l" -> v(mix(18 + c * 10, 92 - sin(t * 85) * 4 + hit * 38, up), 0, -20);
            case "leg_l" -> v(3 + c * 20, 0, 0, 0, Math.max(0, -w) * m, 0);
            case "leg_r" -> v(-3 - c * 20, 0, 0, 0, Math.max(0, w) * m, 0);
            case "shin_l" -> v(-3 - Math.max(0, -w) * 16 * m);
            case "shin_r" -> v(-3 - Math.max(0, w) * 16 * m);
            case "khead" -> v(sin(t * 50) * 5, sin(t * 38) * 16, sin(t * 61) * 5);
            case "ka0" -> v(sin(t * 90) * 6 + sin(t * 330) * 13 * up);
            case "ka1" -> v(sin(t * 90 + 70) * 6 - sin(t * 330) * 13 * up);
            case "kl0" -> v(c * 12 + sin(t * 75) * 5);
            case "kl1" -> v(-c * 12 + sin(t * 75 + 120) * 5);
            default -> v();
        };
    }
}
