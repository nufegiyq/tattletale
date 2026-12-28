package tattletale;
import com.sun.net.httpserver.HttpServer;
import java.io.*;
import java.net.InetSocketAddress;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import io.papermc.paper.event.player.*;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.util.TriState;
import net.minecraft.network.protocol.game.ClientboundSetEntityDataPacket;
import net.minecraft.network.syncher.*;
import org.bukkit.*;
import org.bukkit.attribute.*;
import org.bukkit.command.*;
import org.bukkit.craftbukkit.entity.*;
import org.bukkit.entity.*;
import org.bukkit.event.*;
import org.bukkit.event.entity.*;
import org.bukkit.event.player.*;
import org.bukkit.plugin.java.JavaPlugin;
import org.geysermc.geyser.api.GeyserApi;
import org.geysermc.geyser.api.entity.data.GeyserEntityDataTypes;
import org.geysermc.geyser.api.entity.property.type.*;

/** The Tattletale never bites. He spots you, starts to sniffle, and if he is still around when he has had enough, he calls his mama. */
public class TattletalePlugin extends JavaPlugin implements Listener {
    private static final UUID PACK = UUID.fromString("7a41c0be-35d2-4f68-9b17-e08d2c6fa351");
    private static final int PORT = Integer.getInteger("tattletale.port", 8801);     // only reachable from this computer
    private static final double SPOT = 12, SHY = 7, LOSE = 28, FAR = 40;             // how close he notices you, how close is too close for him, when he feels safe again, how far she follows
    private static final int YELL = 40, SAFE = 200, GIVE_UP = 900, SULK = 600;       // ticks: how long he yells, until he calms down, until she goes home with nobody left to chase, how long she keeps after someone she can't see
    private enum Mood { CALM, SNIFFLING, CALLING, TOLD, LEAVING }
    /** One of the two. 'who' is the player it is all about. */
    private static final class One {
        String kind; Zombie mob; Body body; boolean held, visitor; byte flags; boolean up, loud; Player who; final Map<UUID, Integer> plain = new HashMap<>();
        Mood mood = Mood.CALM; int timer, away, calling, nextSniff, idle, unseen; One mama;      // his
        int age; boolean arrived;                                                               // hers
        boolean mama() { return kind.equals("mama"); }
    }
    private final Map<UUID, One> all = new LinkedHashMap<>(); private final List<Body> falling = new ArrayList<>(); private final Map<UUID, String> ids = new ConcurrentHashMap<>();      // the Geyser extension reads ids
    private final Set<UUID> hasPack = new HashSet<>(); private final Map<String, Rig> rigs = new HashMap<>(); private final Random random = new Random();
    private HttpServer web; private byte[] pack, hash; private volatile String packUrl; private EntityDataAccessor<Byte> flagSlot;

    @Override public void onEnable() {
        saveDefaultConfig();
        try (var in = new BufferedReader(new InputStreamReader(getResource("rig.txt"))); var z = getResource("tattletale-java.zip")) {
            var lines = in.lines().toList(); for (String k : List.of("tattletale", "mama")) rigs.put(k, new Rig(k, lines)); pack = z.readAllBytes(); hash = MessageDigest.getInstance("SHA-1").digest(pack);
            var f = net.minecraft.world.entity.Entity.class.getDeclaredField("DATA_SHARED_FLAGS_ID"); f.setAccessible(true);
            @SuppressWarnings("unchecked") var slot = (EntityDataAccessor<Byte>) f.get(null); flagSlot = slot;
        } catch (Exception e) { throw new IllegalStateException("Could not start the Tattletale", e); }
        System.getProperties().put("tattletale.ids", ids);
        for (World w : getServer().getWorlds()) for (Entity e : w.getEntities()) if (e.getScoreboardTags().contains(Body.TAG) || e.getScoreboardTags().contains("tattletale_mob")) e.remove();
        getServer().getPluginManager().registerEvents(this, this); getServer().getScheduler().runTaskTimer(this, this::tick, 1, 1); checkPack();
    }
    @Override public void onDisable() { if (web != null) web.stop(0); List.copyOf(all.values()).forEach(this::remove); falling.forEach(Body::remove); System.getProperties().remove("tattletale.ids"); }
    private double seconds() { return Math.clamp(getConfig().getDouble("seconds-before-he-calls", 15), 1, 600); }

    // ---- coming and going
    private One make(String kind, Location at) {
        One o = new One(); o.kind = kind; boolean mama = o.mama(); double health = mama ? Math.clamp(getConfig().getDouble("mama-health", 60), 1, 1000) : 20;
        at.getWorld().spawn(at, Zombie.class, CreatureSpawnEvent.SpawnReason.CUSTOM, false, e -> {
            Zombie z = (Zombie) e; if (mama) z.setAdult(); else z.setBaby(); z.setPersistent(false); z.addScoreboardTag("tattletale_mob"); z.addScoreboardTag("tattletale_" + (mama ? "mama" : "kid")); z.setCanPickupItems(false); z.setCanBreakDoors(false); z.getEquipment().clear(); z.setShouldBurnInDay(false);
            z.setDespawnInPeacefulOverride(TriState.FALSE); z.setInvisible(true); z.setRemoveWhenFarAway(false);
            set(z, Attribute.MAX_HEALTH, health); z.setHealth(health); set(z, Attribute.SPAWN_REINFORCEMENTS, 0);
            if (mama) { set(z, Attribute.ATTACK_DAMAGE, 6); set(z, Attribute.KNOCKBACK_RESISTANCE, .5); set(z, Attribute.MOVEMENT_SPEED, .2); set(z, Attribute.FOLLOW_RANGE, FAR); }
            else { set(z, Attribute.MOVEMENT_SPEED, .19); getServer().getMobGoals().removeAllGoals(z); }        // the plugin does his thinking
            ids.put(z.getUniqueId(), kind); o.mob = z; all.put(z.getUniqueId(), o);
        });
        if (!o.mob.isValid()) { forget(o); return null; }
        o.body = new Body(this, o.mob, rigs.get(kind)); for (Player p : at.getWorld().getPlayers()) if (pieces(p)) o.body.show(p);
        return o;
    }
    private static void set(LivingEntity e, Attribute a, double v) { AttributeInstance i = e.getAttribute(a); if (i != null) i.setBaseValue(v); }
    private void forget(One o) { all.remove(o.mob.getUniqueId()); ids.remove(o.mob.getUniqueId()); }
    private void remove(One o) { if (o.body != null) o.body.remove(); forget(o); o.mob.remove(); }
    private void leave(One o) { o.mob.getWorld().spawnParticle(Particle.POOF, o.mob.getLocation().add(0, .7, 0), 14, .3, .5, .3, .02); remove(o); }
    private One herself() { return all.values().stream().filter(One::mama).findFirst().orElse(null); }
    private static boolean fair(Player p) { return p != null && p.isOnline() && !p.isDead() && (p.getGameMode() == GameMode.SURVIVAL || p.getGameMode() == GameMode.ADVENTURE); }
    private static double apart(Entity a, Entity b) { return a.getWorld() == b.getWorld() ? a.getLocation().distance(b.getLocation()) : Double.MAX_VALUE; }

    private void tick() {
        falling.removeIf(b -> !b.tick(false, false));
        for (One o : List.copyOf(all.values())) {
            if (o.body == null || !all.containsKey(o.mob.getUniqueId())) continue;
            if (!o.mob.isValid()) { o.body.remove(); forget(o); continue; }
            if (!o.mob.isInvisible()) o.mob.setInvisible(true);
            if (!o.held) { if (o.mama()) hunt(o); else fret(o); if (!all.containsKey(o.mob.getUniqueId())) continue; }
            boolean up = o.mama() ? o.mob.getTarget() != null : o.mood == Mood.SNIFFLING, loud = o.mood == Mood.CALLING;
            o.body.tick(up, loud); byte f = flags(o.mob); boolean news = f != o.flags || up != o.up || loud != o.loud; o.flags = f; o.up = up; o.loud = loud;
            for (var it = o.plain.entrySet().iterator(); it.hasNext(); ) {        // players without the pieces are told the zombie is not invisible
                var e = it.next(); Player p = Bukkit.getPlayer(e.getKey()); if (p == null) { it.remove(); continue; }
                int wait = e.getValue(); if (wait > 0) e.setValue(wait - 1);
                if (news || wait == 9 || wait == 5 || wait == 1) tell(o, p);
            }
        }
    }

    // ---- the Tattletale
    private void fret(One o) {
        Location at = o.mob.getLocation(); World w = at.getWorld(); int now = getServer().getCurrentTick();
        switch (o.mood) {
            case CALM -> {
                if (now % 5 == 0) for (Player p : w.getPlayers()) if (fair(p) && apart(p, o.mob) < SPOT && o.mob.hasLineOfSight(p)) { spot(o, p); return; }
                if (--o.idle <= 0) { o.idle = 80 + random.nextInt(120); o.mob.getPathfinder().moveTo(at.clone().add(random.nextInt(13) - 6, 0, random.nextInt(13) - 6), .6); }
            }
            case SNIFFLING -> {
                if (!fair(o.who) || apart(o.who, o.mob) > LOSE) { if (++o.away > SAFE) { o.mood = Mood.CALM; o.timer = o.away = 0; o.who = null; } return; }
                o.away = 0; o.timer++; double left = seconds() - o.timer / 20.0; shy(o, now);
                if (--o.nextSniff <= 0) { o.nextSniff = left < 5 ? 14 : 34; w.playSound(at, Sound.ENTITY_FOX_SNIFF, 1.3f, left < 5 ? 1.5f : 1.2f); }
                if (o.timer % (left < 5 ? 4 : 10) == 0) w.spawnParticle(Particle.SPLASH, o.mob.getEyeLocation(), 3, .12, .05, .12, 0);
                if (left <= 0) call(o);
            }
            case CALLING -> {
                if (fair(o.who)) o.mob.lookAt(o.who); if (++o.calling < YELL) return;
                One mama = herself();
                if (mama == null) {
                    Location door = door(o); mama = door == null ? null : make("mama", door);
                    if (mama == null) { o.calling = 0; o.timer = (int) (seconds() * 20) - 100; o.mood = Mood.SNIFFLING; return; }      // nobody came, so he tries again in five seconds
                    mama.visitor = true; set(mama.mob, Attribute.MOVEMENT_SPEED, .32);
                    mama.mob.getWorld().playSound(mama.mob.getLocation(), Sound.ENTITY_RAVAGER_ROAR, 1.6f, 1.2f); mama.mob.getWorld().playSound(mama.mob.getLocation(), Sound.ENTITY_ZOMBIE_AMBIENT, 2, .5f);
                } else if (apart(mama.mob, o.mob) > 64) { o.calling = 0; o.timer = 0; o.mood = Mood.SNIFFLING; return; }                 // she is busy far away
                if (fair(o.who)) { mama.who = o.who; mama.unseen = 0; }
                o.mama = mama; o.mood = Mood.TOLD; o.timer = 0;
            }
            case TOLD -> {
                if (!all.containsKey(o.mama.mob.getUniqueId())) { o.mood = Mood.LEAVING; o.timer = 0; return; }
                shy(o, now);
            }
            case LEAVING -> { shy(o, now); if (++o.timer > 100) leave(o); }
        }
    }
    private void spot(One o, Player p) { if (o.mood != Mood.CALM) return; o.mood = Mood.SNIFFLING; o.who = p; o.timer = o.away = 0; o.nextSniff = 0; o.mob.getPathfinder().stopPathfinding(); o.mob.getWorld().playSound(o.mob.getLocation(), Sound.ENTITY_ZOMBIE_AMBIENT, 1, 1.9f); }
    private void call(One o) {
        o.mood = Mood.CALLING; o.calling = 0; o.mob.getPathfinder().stopPathfinding(); Location at = o.mob.getLocation();
        at.getWorld().playSound(at, Sound.ENTITY_GOAT_SCREAMING_AMBIENT, 2, 1.5f); at.getWorld().playSound(at, Sound.ENTITY_ZOMBIE_AMBIENT, 1.5f, 2);
        for (Player p : at.getWorld().getPlayers()) if (apart(p, o.mob) < LOSE) p.sendActionBar(Component.text("MAMAAAAA!"));
    }
    /** Keeps his distance, but walking up to him is faster than he is. */
    private void shy(One o, int now) {
        if (!fair(o.who) || apart(o.who, o.mob) > LOSE) return;
        Location a = o.mob.getLocation(), b = o.who.getLocation(); double d = a.distance(b);
        if (d >= SHY) { if (!o.mob.getPathfinder().hasPath()) o.mob.lookAt(o.who); return; }
        if ((now + o.mob.getEntityId()) % 8 != 0) return;
        double away = Math.atan2(a.getZ() - b.getZ(), a.getX() - b.getX());
        for (double turn : new double[]{0, .6, -.6, 1.2, -1.2, 1.9, -1.9}) { Location to = ground(a.clone().add(Math.cos(away + turn) * 6, 0, Math.sin(away + turn) * 6)); if (to != null && o.mob.getPathfinder().moveTo(to, 1)) return; }
    }
    /** Where she comes from: open ground a little way off, on his side and not in anyone's face. */
    private Location door(One o) {
        Location a = o.mob.getLocation(); double base = o.who != null && o.who.getWorld() == a.getWorld() ? Math.atan2(a.getZ() - o.who.getZ(), a.getX() - o.who.getX()) : random.nextDouble() * 6.28;
        for (double far : new double[]{10, 7, 4, 1.5}) for (int i = 0; i < 9; i++) {
            double turn = base + (i % 2 == 0 ? i : -i - 1) * .2; Location g = ground(a.clone().add(Math.cos(turn) * far, 0, Math.sin(turn) * far)); if (g == null) continue;
            if (a.getWorld().getPlayers().stream().anyMatch(p -> p.getLocation().distanceSquared(g) < 9)) continue;
            var path = o.mob.getPathfinder().findPath(g); if (path == null || !path.canReachFinalPoint()) continue;      // never behind a wall or down a hole
            g.setDirection(a.toVector().subtract(g.toVector())); g.setPitch(0); return g;
        }
        return null;
    }

    // ---- Mama
    private void hunt(One o) {
        o.age++; Player t = o.mob.getTarget() instanceof Player p ? p : null; Location at = o.mob.getLocation();
        if (o.visitor && !o.arrived && (o.age > 160 || o.who != null && apart(o.who, o.mob) < 6)) { o.arrived = true; set(o.mob, Attribute.MOVEMENT_SPEED, .2); }
        if (o.age % 90 == 0 && t != null) at.getWorld().playSound(at, Sound.ENTITY_ZOMBIE_AMBIENT, 1.3f, .55f);
        if (o.age % 10 != 0) return;
        if (t != null && fair(t) && (o.who == null || !fair(o.who) || apart(o.who, o.mob) > FAR)) { o.who = t; o.unseen = 0; }
        if (fair(o.who) && apart(o.who, o.mob) < FAR) {
            o.unseen = o.mob.hasLineOfSight(o.who) ? 0 : o.unseen + 10;
            if (o.unseen < SULK) { if (t != o.who) o.mob.setTarget(o.who); o.idle = 0; return; }        // out of reach is not out of trouble: she waits below
        }
        if (o.mob.getTarget() != null) { o.who = null; o.mob.setTarget(null); }
        if (o.visitor && (o.idle += 10) > GIVE_UP) leave(o);
    }

    // ---- who sees what
    private byte flags(Entity e) { return ((CraftEntity) e).getHandle().getEntityData().get(flagSlot); }
    private void send(One o, Player p, byte f) { ((CraftPlayer) p).getHandle().connection.send(new ClientboundSetEntityDataPacket(o.mob.getEntityId(), List.of(SynchedEntityData.DataValue.create(flagSlot, f)))); }
    private void tell(One o, Player p) { send(o, p, (byte) (o.flags & ~0x20)); if (bedrock(p)) Phone.tell(p, o); }
    private static boolean bedrock(Player p) { return Bukkit.getPluginManager().isPluginEnabled("Geyser-Spigot") && Phone.uses(p); }
    private static final class Phone {
        static boolean uses(Player p) { return GeyserApi.api().connectionByUuid(p.getUniqueId()) != null; }
        static void tell(Player p, One o) {
            var c = GeyserApi.api().connectionByUuid(p.getUniqueId()); if (c == null) return;
            var z = c.entities().byJavaId(o.mob.getEntityId()); if (z == null) return;
            if (o.mama() && System.getProperties().get("tattletale.chase") instanceof GeyserBooleanEntityProperty b) z.updatePropertiesBatched(u -> u.update(b, o.up));
            if (!o.mama() && System.getProperties().get("tattletale.mood") instanceof GeyserIntEntityProperty b) z.updatePropertiesBatched(u -> u.update(b, o.loud ? 2 : o.up ? 1 : 0));
            z.override(GeyserEntityDataTypes.SCALE, 1f); z.override(GeyserEntityDataTypes.WIDTH, o.mama() ? .7f : .5f); z.override(GeyserEntityDataTypes.HEIGHT, o.mama() ? 2.2f : 1.1f);
        }
    }
    private boolean pieces(Player p) { return hasPack.contains(p.getUniqueId()) && !bedrock(p); }
    @EventHandler public void onTrack(PlayerTrackEntityEvent e) { One o = all.get(e.getEntity().getUniqueId()); if (o != null && !pieces(e.getPlayer())) o.plain.put(e.getPlayer().getUniqueId(), 10); }
    @EventHandler public void onUntrack(PlayerUntrackEntityEvent e) { One o = all.get(e.getEntity().getUniqueId()); if (o != null) o.plain.remove(e.getPlayer().getUniqueId()); }
    @EventHandler public void onJoin(PlayerJoinEvent e) { hasPack.remove(e.getPlayer().getUniqueId()); offerPack(e.getPlayer()); }
    private void offerPack(Player p) { String url = packUrl; if (url != null && !bedrock(p)) p.addResourcePack(PACK, url, hash, "This lets you see the Tattletale and Mama properly.", false); }
    /** Java players are only sent to the address if it holds exactly the pack this plugin was built with. Until then they see plain zombies. */
    private void checkPack() {
        String set = getConfig().getString("java-pack-url"), url = set == null ? "" : set.trim(); packUrl = null;
        if (web != null) { web.stop(0); web = null; }
        if (url.isEmpty()) { getLogger().info("No java-pack-url, so Java players see plain zombies"); return; }
        if (url.equals("local")) try {
            web = HttpServer.create(new InetSocketAddress("127.0.0.1", PORT), 0);
            web.createContext("/tattletale.zip", x -> { x.getResponseHeaders().set("Content-Type", "application/zip"); x.sendResponseHeaders(200, pack.length); try (OutputStream o = x.getResponseBody()) { o.write(pack); } }); web.start();
            url = "http://127.0.0.1:" + PORT + "/tattletale.zip";
        } catch (IOException e) { getLogger().warning("Could not serve the Java pack: " + e.getMessage()); return; }
        String at = url;
        getServer().getScheduler().runTaskAsynchronously(this, () -> {
            String wrong;
            try (var http = java.net.http.HttpClient.newBuilder().followRedirects(java.net.http.HttpClient.Redirect.NORMAL).connectTimeout(java.time.Duration.ofSeconds(15)).build()) {
                var r = http.send(java.net.http.HttpRequest.newBuilder(java.net.URI.create(at)).timeout(java.time.Duration.ofSeconds(30)).build(), java.net.http.HttpResponse.BodyHandlers.ofByteArray());
                wrong = r.statusCode() != 200 ? "it answered " + r.statusCode() : Arrays.equals(r.body(), pack) ? null : "it holds a different file";
            } catch (Exception e) { wrong = e.getClass().getSimpleName() + " " + e.getMessage(); }
            String why = wrong; if (!isEnabled()) return;
            getServer().getScheduler().runTask(this, () -> {
                if (why == null) { packUrl = at; getLogger().info("Java pack checked and ready"); Bukkit.getOnlinePlayers().stream().filter(p -> !hasPack.contains(p.getUniqueId())).forEach(this::offerPack); }
                else getLogger().warning("Java pack not used: " + why + ". Java players see plain zombies. Fix it, then type: tattletale pack");
            });
        });
    }
    @EventHandler public void onPack(PlayerResourcePackStatusEvent e) {
        if (!PACK.equals(e.getID())) return;
        Player p = e.getPlayer(); getLogger().info("Java pack: " + e.getStatus());
        if (e.getStatus() != PlayerResourcePackStatusEvent.Status.SUCCESSFULLY_LOADED) return;
        hasPack.add(p.getUniqueId()); for (One o : all.values()) if (o.body != null) { if (o.plain.remove(p.getUniqueId()) != null) send(o, p, flags(o.mob)); o.body.show(p); }
    }
    @EventHandler public void onQuit(PlayerQuitEvent e) { hasPack.remove(e.getPlayer().getUniqueId()); for (One o : all.values()) { o.plain.remove(e.getPlayer().getUniqueId()); if (o.body != null) o.body.hide(e.getPlayer()); } }

    // ---- fighting: the game itself decides hits and damage
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true) public void onHurt(EntityDamageEvent e) {
        One o = all.get(e.getEntity().getUniqueId()); if (o == null || o.body == null) return;
        o.body.hurt(); Player by = !(e instanceof EntityDamageByEntityEvent b) ? null : b.getDamager() instanceof Player p ? p : b.getDamager() instanceof Projectile s && s.getShooter() instanceof Player q ? q : null;
        if (!o.mama() && !o.held && fair(by)) spot(o, by);
    }
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true) public void onBite(EntityDamageByEntityEvent e) { One o = all.get(e.getDamager().getUniqueId()); if (o != null && o.body != null) o.body.punch(); }
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true) public void onDeath(EntityDeathEvent e) {
        One o = all.get(e.getEntity().getUniqueId()); if (o != null) e.setDroppedExp(o.mama() ? 25 : 8);
    }
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true) public void onDead(EntityDeathEvent e) {
        One o = all.get(e.getEntity().getUniqueId()); if (o == null) return;
        forget(o); if (o.body != null) { o.body.topple(); falling.add(o.body); }
        for (UUID u : o.plain.keySet()) if (Bukkit.getPlayer(u) instanceof Player p) { o.flags = flags(o.mob); tell(o, p); }
    }
    /** The sun must not get him before you do. Real fire, lava and flaming arrows still work. */
    @EventHandler(ignoreCancelled = true) public void onSun(EntityCombustEvent e) { if (!(e instanceof EntityCombustByBlockEvent) && !(e instanceof EntityCombustByEntityEvent) && all.containsKey(e.getEntity().getUniqueId())) e.setCancelled(true); }
    @EventHandler public void onTurn(EntityTransformEvent e) { if (all.containsKey(e.getEntity().getUniqueId())) e.setCancelled(true); }   // no turning into a drowned

    // ---- for operators
    @Override public boolean onCommand(CommandSender s, Command c, String label, String[] a) {
        String kind = c.getName(), w = a.length == 0 ? "come" : a[0]; boolean mama = kind.equals("mama"); Player p = a.length > 1 ? Bukkit.getPlayerExact(a[1]) : s instanceof Player q ? q : null;
        switch (w) {
            case "come" -> {
                if (p == null) { s.sendMessage("Say who for: " + kind + " come NAME"); return true; }
                if (mama && herself() != null) { s.sendMessage("Mama is already here. There is only one of her."); return true; }
                if (all.size() >= 12) { s.sendMessage("That's plenty of them already."); return true; }
                Location l = p.getLocation(); double yaw = Math.toRadians(l.getYaw()); One o = null;
                for (double far : new double[]{8, 6, 4}) { Location g = ground(l.clone().add(-Math.sin(yaw) * far, 0, Math.cos(yaw) * far)); if (g == null) continue; g.setYaw(l.getYaw() + 180); g.setPitch(0); o = make(kind, g); break; }
                if (o == null) { s.sendMessage("No room here. Try somewhere more open."); return true; }
                s.sendMessage(mama ? "Mama is here." : "The Tattletale is here. Be quick.");
                if (p.getWorld().getDifficulty() == Difficulty.PEACEFUL) s.sendMessage("It is peaceful, so nobody gets hurt.");
                else if (!fair(p)) s.sendMessage(mama ? "She ignores you in creative. For a fight: /gamemode survival" : "He ignores you in creative. Type /tattletale call to hear him yell, or /gamemode survival for the real thing.");
            }
            case "call" -> {
                if (mama) return false;
                One o = all.values().stream().filter(x -> !x.mama() && (x.mood == Mood.CALM || x.mood == Mood.SNIFFLING)).min(Comparator.comparingDouble(x -> p == null ? 0 : apart(p, x.mob))).orElse(null);
                if (o == null) { s.sendMessage("There's nobody to call her. Type /tattletale first."); return true; }
                o.held = false; o.mob.setAware(true); if (o.who == null) o.who = p; call(o); s.sendMessage("Now you've done it.");
            }
            case "stay", "walk" -> { boolean go = w.equals("walk"); for (One o : all.values()) if (o.kind.equals(kind)) { o.held = !go; o.mob.setAware(go); if (!go) o.mob.getPathfinder().stopPathfinding(); } s.sendMessage(go ? "Off they go." : "Standing still."); }
            case "remove" -> { var mine = all.values().stream().filter(o -> mama ? o.mama() : true).toList(); mine.forEach(this::remove); s.sendMessage("Removed " + mine.size() + "."); }
            case "pack" -> { if (mama) return false; reloadConfig(); checkPack(); s.sendMessage("Checking the Java pack address. The result goes to the server log."); }
            default -> { return false; }
        }
        return true;
    }
    private static Location ground(Location at) {
        for (int d : new int[]{0, 1, -1, 2, -2, 3, -3}) { Location q = at.clone().add(0, d, 0); if (q.getBlock().isPassable() && !q.getBlock().isLiquid() && q.clone().add(0, 1, 0).getBlock().isPassable() && q.clone().add(0, -1, 0).getBlock().isSolid()) { q.setY(q.getBlockY()); return q; } }
        return null;
    }
}
