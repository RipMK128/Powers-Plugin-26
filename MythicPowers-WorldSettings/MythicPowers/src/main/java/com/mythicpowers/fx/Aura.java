package com.mythicpowers.fx;

import com.mythicpowers.MythicPowers;
import com.mythicpowers.power.Power;
import com.mythicpowers.power.PowerManager;
import com.mythicpowers.power.Theme;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Sound;
import org.bukkit.SoundCategory;
import org.bukkit.World;
import org.bukkit.entity.Entity;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Minecart;
import org.bukkit.entity.Player;
import org.bukkit.metadata.MetadataValue;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.Transformation;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.logging.Level;

/**
 * The orb of your power (its own 3D orb since 2.1.0, see Heads) that is with you all the time.
 * <p>
 * 2.2.0: there is ONE orb. It floats at your left side (vfx.aura-orb-side), and it is just there: it never turns around itself, and since
 * 2.11.1 it doesn't turn with you either. It bobs up and down a little and reacts to what you do:
 *  - it flies out of you when it appears, and comes closer while you sneak
 *  - every cast throws it forward for a moment (an ultimate further, higher and bigger)
 *  - when an ability is ready again it pops, with a soft chime only you hear, and it pops bigger when you unlock one
 *    (vfx.aura-orb-cooldowns, vfx.aura-orb-chime)
 *  - it pops with a little burst of light, and leaves a stream of light behind it while you run or fly
 * <p>
 * A player who doesn't want an orb turns it off with /power orbs off, and one who doesn't want light around them with /power particles
 * off: then their orb leaves none either (2.9.2).
 * <p>
 * From 1.37.0 to 2.1.0 several orbs (vfx.aura-orbs) circled every player, every power in its own pattern (Orbit), each orb
 * one of the abilities. vfx.aura-orb-style: circle brings them back: the second half of this class.
 * <p>
 * 2.8.0: the orb at a player's side rides them, but only in games (Riding): so it moves with them every frame and never lags. 2.8.1:
 * only in the player's own game. In 2.8.0 it did so in everybody's, and Minecraft hides the name of a player whom something rides.
 * Everybody else is sent it like the player themself, so it moves exactly like them (follow).
 * <p>
 * 2.11.1: a player sees their own orb where everybody else sees it, beside them. From 2.8.0 to 2.11.0 theirs was in the corner of their
 * view, small, and went wherever they looked: with F5 it was a speck above their head.
 */
public final class Aura {

    /** What one of a player's abilities is doing right now. */
    private enum Charge { READY, COOLING, ASLEEP }

    private static final long LONG_AGO = -1_000_000L;

    /** Runs (2 ticks each) an orb takes to fly out of the player when it appears. */
    private static final int BIRTH = 5;

    /** How long a cast moves an orb, in runs: an ability, an ultimate. */
    private static final int FLARE = 6;
    private static final int ULT_FLARE = 12;

    /** How long an orb stays popped (bigger) when an ability is ready again, in runs. */
    private static final int POP = 2;

    /** What a player's orb (or orbs) is made of, and what it reacts to: their abilities and their last cast. */
    private static class State {
        final Power power;
        final List<ItemDisplay> displays;
        /** The run it appeared: it flies out of the player first (BIRTH). */
        final long born;
        /** How fast the player moves sideways, in blocks per tick. */
        double speed;
        /** Where they were in the last run (for the orb at their side). */
        Location lastSeen;
        /** Each slot's state; null until they are first read. */
        final Charge[] charge = new Charge[Power.SLOTS];
        /** The run each slot was ready again (its orb pops) and the run it was unlocked (it pops bigger). */
        final long[] readyAt = new long[Power.SLOTS];
        final long[] wokeAt = new long[Power.SLOTS];
        /** The player's kills at the last read, to tell an unlock from the end of a silence. */
        int kills;
        /** The last cast: the run it began, whether it was the ultimate, and how far earlier casts whirled circling orbs. */
        long flareAt = LONG_AGO;
        boolean ultFlare;
        double whirled;

        State(Power power, List<ItemDisplay> displays, long born) {
            this.power = power;
            this.displays = displays;
            this.born = born;
            Arrays.fill(readyAt, LONG_AGO);
            Arrays.fill(wokeAt, LONG_AGO);
        }
    }

    private final MythicPowers plugin;
    private final Map<UUID, State> orbs = new HashMap<>();

    public Aura(MythicPowers plugin) {
        this.plugin = plugin;
        Bukkit.getScheduler().runTaskTimer(plugin, this::turn, 1L, 1L);
    }

    // ------------------------------------------------------------------ settings

    /** True for one orb at the player's side (vfx.aura-orb-style: side, the default), false for orbs that circle them. */
    public boolean beside() {
        return !"circle".equalsIgnoreCase(plugin.getConfig().getString("vfx.aura-orb-style", "side").trim());
    }

    /** False if this server has no orbs next to players at all (vfx.aura-shards). */
    public boolean allowed() {
        return plugin.getConfig().getBoolean("vfx.aura-shards", true);
    }

    /** Which side the orb floats at (vfx.aura-orb-side): 1 = the player's left, -1 = their right. */
    private int hand() {
        return "right".equalsIgnoreCase(plugin.getConfig().getString("vfx.aura-orb-side", "left").trim()) ? -1 : 1;
    }

    /** How high the orb at the side floats above the feet of a player who stands, in blocks (vfx.aura-orb-height). */
    private double height() {
        return clamp(plugin.getConfig().getDouble("vfx.aura-orb-height", 1.3), 0, 4);
    }

    /** How big an orb is (vfx.aura-orb-size). */
    private float size() {
        return (float) clamp(plugin.getConfig().getDouble("vfx.aura-orb-size", 0.9), 0.05, 2.0);
    }

    /** How far from the player's middle an orb floats, in blocks (vfx.aura-orb-distance). */
    private double distance() {
        return clamp(plugin.getConfig().getDouble("vfx.aura-orb-distance", 1.0), 0.3, 5.0);
    }

    /** How many orbs circle each player (vfx.aura-orbs, 1 to 12), the same for every power (only with style circle). */
    private int count() {
        return Math.max(1, Math.min(12, plugin.getConfig().getInt("vfx.aura-orbs", 3)));
    }

    /** vfx.aura-orb-cooldowns: an orb pops when an ability is ready again. */
    private boolean react() {
        return plugin.getConfig().getBoolean("vfx.aura-orb-cooldowns", true);
    }

    /** vfx.aura-orb-glow (1.45.0, off by default): a glowing outline around orbs (only with vfx.glow-outlines). */
    private boolean orbGlow() {
        return plugin.getConfig().getBoolean("vfx.aura-orb-glow", false) && plugin.getConfig().getBoolean("vfx.glow-outlines", true);
    }

    // ------------------------------------------------------------------ every 2 ticks

    /**
     * Called every 2 ticks (one run) for each player that has a power, in a world where powers are on.
     * @param vanished true if the player is hidden by a vanish plugin (see vanished)
     */
    public void tick(Player p, Power power, long tick, boolean vanished) {
        // 2.8.0: the orb at their side stays with a player who is invisible or vanished, but only they see it (hide)
        boolean hidden = !allowed() || !plugin.powers().orbOn(p)
                || p.isDead()
                || p.getGameMode() == GameMode.SPECTATOR
                || !beside() && (vanished || p.hasPotionEffect(PotionEffectType.INVISIBILITY));
        if (hidden) {
            remove(p);
            return;
        }
        if (beside()) tickBeside(p, power, tick, vanished);
        else tickCircle(p, power, tick);
    }

    /**
     * Looks at the player's three abilities (ready, recharging or asleep) and reacts to what changed since the last look:
     * one that was just cast starts a flare, one that is ready again makes its orb pop (with a chime only the player
     * hears), one that was just unlocked makes it pop bigger.
     */
    private void readCharges(Player p, Power power, State o, long tick, boolean react) {
        PowerManager pm = plugin.powers();
        int kills = pm.kills(p);
        boolean silenced = pm.silenceRemaining(p) > 0;
        boolean first = o.charge[0] == null;
        int chime = 0;
        for (int slot = 1; slot <= Power.SLOTS; slot++) {
            int s = slot - 1;
            int need = pm.requiredKills(power, slot);
            Charge c;
            if (kills < need || !pm.abilityEnabled(power, slot) || silenced) {
                // locked, turned off, or the player is silenced
                c = Charge.ASLEEP;
            } else {
                c = pm.remaining(p, slot) > 0 ? Charge.COOLING : Charge.READY;
            }
            Charge was = o.charge[s];
            o.charge[s] = c;
            if (first || was == c) continue;
            if (was == Charge.READY && c == Charge.COOLING) {
                // just cast (the orb at a player's side knows it already: cast)
                if (tick - o.flareAt > 3) startFlare(o, tick, Power.isUltimateSlot(slot));
            } else if (c == Charge.READY) {
                o.readyAt[s] = tick;
                if (was == Charge.ASLEEP && o.kills < need) {
                    // just unlocked (the unlock has its own sound and title)
                    o.wokeAt[s] = tick;
                } else {
                    // recharged, or the silence is over
                    chime = Math.max(chime, slot);
                }
            }
        }
        o.kills = kills;
        if (chime > 0 && react && plugin.getConfig().getBoolean("vfx.aura-orb-chime", true)) chime(p, chime);
    }

    /** A soft chime only the player hears: one of their abilities is ready again (the ultimate rings deeper). */
    private static void chime(Player p, int slot) {
        Location at = p.getLocation();
        if (Power.isUltimateSlot(slot)) {
            Sounds.playTo(p, at, Sound.BLOCK_AMETHYST_BLOCK_RESONATE, SoundCategory.PLAYERS, 0.8f, 1.1f);
            Sounds.playTo(p, at, Sound.BLOCK_AMETHYST_BLOCK_CHIME, SoundCategory.PLAYERS, 1.0f, 1.3f);
        } else {
            Sounds.playTo(p, at, Sound.BLOCK_AMETHYST_BLOCK_CHIME, SoundCategory.PLAYERS, 0.9f, slot == 1 ? 1.5f : 1.75f);
        }
    }

    /** A cast begins at that run. */
    private static void startFlare(State o, long tick, boolean ult) {
        o.whirled = whirl(o, tick);
        o.flareAt = tick;
        o.ultFlare = ult;
    }

    /** How far into a cast's flare the orb is at run t: 0 = not at all, 1 = all the way (it goes out and comes back). */
    private static double flare(State o, double t) {
        double u = (t - o.flareAt) / (o.ultFlare ? ULT_FLARE : FLARE);
        return u <= 0 || u >= 1 ? 0 : Math.sin(Math.PI * u);
    }

    /** How much bigger an orb is at run t because its ability is ready again (1 = not at all): a short pop. */
    private static double popped(double t, long ready, long woke) {
        if (t >= woke && t <= woke + POP + 1) return 1.35;
        return t >= ready && t <= ready + POP ? 1.2 : 1;
    }

    /**
     * The power says something to its player (2.3.0, chat.FirstWords): the orb at their side swells a little with every
     * syllable (1 to 12 of them). Orbs that circle a player (vfx.aura-orb-style) don't.
     */
    public void speak(Player p, int syllables) {
        if (!(orbs.get(p.getUniqueId()) instanceof Beside o)) return;
        // its shape is sent every other run while it is lively (tickBeside): the pulse starts in one of those runs
        long from = o.run + 1;
        if (Math.floorMod(from + o.phase, 2) != 0) from++;
        o.talkFrom = from;
        o.talkTo = from + 4L * Math.max(1, Math.min(12, syllables));
    }

    /** How much bigger an orb is at run t because it is talking (1 = not at all): one soft pulse every 8 ticks. */
    private static double talking(Beside o, double t) {
        return t <= o.talkFrom || t >= o.talkTo ? 1 : 1 + 0.06 * (1 - Math.cos((t - o.talkFrom) * Math.PI / 2));
    }

    /** A little burst of light where an orb pops (a big one when its ability was just unlocked). */
    private void burst(Location at, Theme t, boolean woke) {
        if (woke) {
            plugin.displays().flash(at, t.accent(), 0.7f, 6);
            plugin.displays().burst(at, t, 8, 0.9, 9);
        } else {
            plugin.displays().burst(at, t, 4, 0.45, 7);
        }
    }

    private static double clamp(double v, double lo, double hi) {
        return Math.max(lo, Math.min(hi, v));
    }

    /**
     * True if the player is hidden by a vanish plugin (SuperVanish, PremiumVanish, EssentialsX... mark them "vanished")
     * or some other player can't see them. Their orbs and sparks would give them away, so those are not shown.
     */
    public boolean vanished(Player p) {
        for (MetadataValue v : p.getMetadata("vanished")) {
            if (v.asBoolean()) return true;
        }
        for (Player other : Bukkit.getOnlinePlayers()) {
            if (other != p && !other.canSee(p)) return true;
        }
        return plugin.combat().hidden(p);
    }

    /** True if something removed an orb, or it is in another world or far away (a teleport): then it is made again. */
    private static boolean broken(State o, Location feet) {
        for (ItemDisplay d : o.displays) {
            if (!d.isValid() || !d.getWorld().equals(feet.getWorld()) || d.getLocation().distanceSquared(feet) > 144) return true;
        }
        return false;
    }

    /**
     * A new orb: a speck in the middle of the player that flies out to its place (BIRTH).
     * @param turned how it is turned, now and later
     * @param middle where the middle of the player is from there
     */
    private ItemDisplay speck(Location at, Power power, Quaternionf turned, Vector3f middle) {
        ItemDisplay d = plugin.displays().orb(at, power, 0.001f, 0, turned);
        // Displays.orb outlines it in the power's colour; these don't glow unless vfx.aura-orb-glow is on
        if (!orbGlow()) d.setGlowing(false);
        d.setTransformation(new Transformation(middle, turned, new Vector3f(0.001f, 0.001f, 0.001f), new Quaternionf()));
        return d;
    }

    public void remove(Player p) {
        State o = orbs.remove(p.getUniqueId());
        if (o == null) return;
        for (ItemDisplay d : o.displays) plugin.displays().remove(d);
    }

    public void removeAll() {
        for (State o : orbs.values()) {
            for (ItemDisplay d : o.displays) plugin.displays().remove(d);
        }
        orbs.clear();
    }

    // ------------------------------------------------------------------ one orb at the player's side (2.2.0, rides them since 2.8.0)

    /** How far in front of the player's middle the orb floats, in blocks: a little behind the shoulder, so it isn't in the way in first person. */
    private static final double FRONT = -0.3;

    /**
     * How far somebody who stands still can look around before the orb comes along, in degrees: away from it, and towards it (a little less, so
     * that it isn't in front of their eyes then). It is at the side of their body, and the game doesn't turn that either while they only look
     * around (it does at 50).
     */
    private static final float STAY = 35f, STAY_TOWARDS = 20f;

    /** How fast somebody has to be for the game to turn their body the way they look, in blocks per tick. */
    private static final double WALKS = 0.05;

    /** Half as wide as an orb of size 1, in blocks: that much room it needs between its middle and a wall. */
    private static final double HALF = 0.43;

    /**
     * Where it looks for room when a wall is in the way at the player's side, in radians from its usual place: around their back (1.28 is right
     * behind them), in steps small enough to find the middle of a tunnel.
     */
    private static final double[] AROUND = {0, -0.2, 0.2, 0.4, 0.6, 0.8, 1.0, 1.2, 1.4, 1.6, 1.8};

    /** The same for an orb that is close to them: behind them first. (Beside them they would see it whenever they look down.) */
    private static final double[] BEHIND = {1.28, 1.1, 1.46, 0.9, 1.64, 0.7, 1.82, 0.5, 0.3, 0};

    /** Where there is no room for it anywhere it gets smaller: how big it is then, and how much of the way out it has to get at that size. */
    private static final double[][] SMALLER = {{1, 0.9}, {0.7, 0.6}, {0.4, 0.3}};

    /** Runs between two shapes of the orb while nothing happens: every game glides it from one to the next. */
    private static final int CALM = 5;

    /**
     * Where and how big the orb is in one run: which side, how far out and in front (blocks from the player's middle), how high up from the
     * feet, its size, and if it pops.
     */
    private record Pose(int hand, double out, double front, double up, float size, boolean react) {}

    /**
     * The orb at a player's side: `shared` is what everybody else sees, `own` what the player sees, both at the same place.
     * <p>
     * 2.8.0: in the player's own game theirs rides them (Riding), so it moves with them every frame, and what is left to do is to keep it at
     * their side when they turn. Until 2.7.0 the orbs were sent after the player, ahead of where they were by a guess: they trailed behind
     * or shook, and were made anew after a teleport.
     */
    private static final class Beside extends State {
        final ItemDisplay shared;
        final ItemDisplay own;
        /** How the two are turned: always the same way, wherever the player looks. */
        final Quaternionf turned;
        /** A number of its own (0 to 9), so that not every orb on the server is sent its shape in the same tick. */
        final int phase;
        /** Where the player's own one is for the server, and where the shared one was sent last. */
        Location base;
        Location at;
        /** Which way the player looked last, and how many degrees of that the orb didn't come along (STAY). */
        float look = Float.NaN;
        float off;
        /** The tick of that, and how much further the player's own one goes (turned). */
        int turnedAt = -1;
        float lead;
        /** The room there is for it (room): how much of the way out it gets, how far around the player's back it is, and how big it can be. */
        double free = 1;
        double around;
        double small = 1;
        /** Where that was looked up last, and whether it is still on its way there. */
        Location roomAt;
        float roomSide;
        float roomSize;
        boolean easing;
        /** For how many more runs the player's game is told again that it rides them. */
        int seat = 4;
        /** The last run, and how the orb was in it. */
        long run;
        Pose pose;
        /** What the player's own one was sent last: which way their side was, and where it was from there. */
        float sentSide = Float.NaN;
        double sentOut = -1;
        double sentUp = -1;
        double sentSize = -1;
        boolean glowing;
        int glowRgb;
        /** Whom the shared one is hidden from, because they can't see the player. */
        final java.util.Set<UUID> unseen = new java.util.HashSet<>();
        boolean invisible;
        /** The runs in which it talks (speak). */
        long talkFrom = LONG_AGO;
        long talkTo = LONG_AGO;

        Beside(Power power, ItemDisplay shared, ItemDisplay own, Quaternionf turned, Location base, long born, int phase) {
            super(power, List.of(shared, own), born);
            this.shared = shared;
            this.own = own;
            this.turned = turned;
            this.phase = phase;
            this.base = base;
            // Displays.orb gives it an outline in the power's colour only while vfx.glow-outlines is on (see speck)
            this.glowing = shared.isGlowing();
            this.glowRgb = glowing ? power.theme().rawPrimary().asRGB() : -1;
        }

        /** The way the player's body looks, for the orb: its place is at the side of that. */
        float side() {
            return look - off;
        }
    }

    /** Sends the message that lets an orb ride (null until the first orb, or for good if this server can't: see rides). */
    private Riding riding;
    private boolean asked;

    /** True if orbs ride their players on this server. */
    private boolean rides(Player anyone) {
        if (!asked) {
            asked = true;
            riding = Riding.create(anyone, plugin.getLogger());
        }
        return riding != null;
    }

    /** One run of the orb at a player's side. */
    private void tickBeside(Player p, Power power, long tick, boolean vanished) {
        Location feet = p.getLocation();
        float yaw = feet.getYaw();
        // (nothing about where the orbs are depends on where the player looks, except which side is their left)
        feet.setYaw(0f);
        feet.setPitch(0f);
        // (where a game puts what rides a player: on top of their head)
        Location base = feet.clone().add(0, p.getHeight(), 0);
        boolean react = react();
        Pose f = pose(p, react);
        State was = orbs.get(p.getUniqueId());
        Beside o;
        if (was instanceof Beside b && b.power == power && there(b, feet)) {
            o = b;
        } else {
            // something took it away, or they are in another world: it is back at once, without flying out of them again
            Beside again = was instanceof Beside b && was.power == power ? b : null;
            remove(p);
            o = appear(p, power, feet, base, yaw, again, tick, f);
        }
        o.run = tick;
        o.pose = f;
        // every 4 ticks (every other run): a look at their abilities
        if (tick % 2 == 0 || o.charge[0] == null) readCharges(p, power, o, tick, react);

        o.speed = o.lastSeen == null ? 0 : Math.min(3, Math.hypot(base.getX() - o.lastSeen.getX(), base.getZ() - o.lastSeen.getZ()) / 2);
        o.lastSeen = base;
        turned(p, o, yaw, f.hand());
        // (while the server is busy: every other time, and while nothing changes: now and then, for a block that somebody puts there)
        if (plugin.displays().load() == 0 || tick % 2 == 0) {
            float side = o.side();
            boolean same = o.roomAt != null && o.roomAt.distanceSquared(feet) < 1e-4 && Math.abs(between(o.roomSide, side)) < 1 && o.roomSize == f.size();
            if (!same || o.easing || (tick + o.phase) % 6 < 2) room(o, feet, f, false);
            o.roomAt = feet;
            o.roomSide = side;
            o.roomSize = f.size();
        }
        follow(o, feet, f);
        tell(p, o);
        ride(p, o, base, tick);
        if (tick % 5 == 0 || tick == o.born) hide(p, o);
        if (tick == o.born + 1) shape(p, o, tick + BIRTH, BIRTH * 2, f);
        if (tick <= o.born + BIRTH) return;

        // its shape (its size, and how it bobs): at once when something happens, else now and then
        long ready = react ? latest(o.readyAt) : LONG_AGO;
        boolean lively = tick < o.flareAt + (o.ultFlare ? ULT_FLARE : FLARE) || tick <= ready + 5 || tick <= o.talkTo;
        int every = plugin.displays().load() >= 1 ? 2 : 1;
        int step = (lively ? 2 : CALM) * every;
        boolean now = o.flareAt == tick || ready == tick || Math.abs(f.size() * o.small - o.sentSize) > 0.02, due = (tick + o.phase) % step == 0;
        // (they turned, sneak, swim, fly with an elytra, or a wall is in the way: the shared one was sent there already, see follow)
        boolean moved = !now && moved(o, f);
        if (now) shape(p, o, tick + 1.5, 3, f);
        else if (due) shape(p, o, tick + step, step * 2, f);
        if (moved) shapeOwn(p, o, tick + every, 2 * every, f);

        Theme t = power.theme();
        // (light that everybody sees would give away a player who is invisible or vanished)
        if (vanished || o.invisible) return;
        if (ready == tick && plugin.powers().particles(p)) burst(around(feet, place(o, tick + 1.5, f, o.side())), t, latest(o.wokeAt) == tick);
        // while the player runs or flies it leaves a stream of light behind (none while the server is overloaded)
        if (o.speed > 0.15 && tick % (o.speed > 0.35 ? 1 : 2) == 0 && streams(p)) {
            plugin.displays().sprite(t, around(feet, place(o, tick, f, o.side())), tick % 4 < 2 ? t.primary() : t.accent(), 170, 0.12f, 8);
        }
    }

    /**
     * Every tick (2.11.1): whoever turns keeps their own orb at their side. The runs (every 2 ticks) would do, but it is the one thing about it
     * that their game can't do by itself, so it shouldn't wait.
     */
    private void turn() {
        if (orbs.isEmpty() || plugin.displays().load() >= 1) return;
        for (Map.Entry<UUID, State> en : orbs.entrySet()) {
            if (!(en.getValue() instanceof Beside o) || o.pose == null || o.run <= o.born + BIRTH) continue;
            Player p = Bukkit.getPlayer(en.getKey());
            if (p == null || !o.own.isValid() || p.getWorld() != o.own.getWorld()) continue;
            turned(p, o, p.getLocation().getYaw(), o.pose.hand());
            if (moved(o, o.pose)) shapeOwn(p, o, o.run + 1.5, 2, o.pose);
        }
    }

    /**
     * The player looks this way now. While they stand there the orb stays where it is, until they turn further than STAY: it is at the side of
     * their body, and that doesn't turn either while they only look around. While they walk it is always exactly at their side.
     * <p>
     * Until their game hears of it they have turned on, by more the longer their connection takes: whoever turns towards their orb would have it
     * in front of their eyes for a moment. So then their own one goes further (lead), by as much as they turn in that time.
     */
    private static void turned(Player p, Beside o, float yaw, int hand) {
        int now = Bukkit.getCurrentTick(), ticks = o.turnedAt < 0 ? 1 : Math.min(4, now - o.turnedAt);
        if (ticks <= 0) return;
        o.turnedAt = now;
        float by = Float.isNaN(o.look) ? 0 : between(o.look, yaw), before = o.off;
        o.look = yaw;
        if (o.speed > WALKS) o.off *= (float) Math.pow(0.75, ticks);
        else o.off = (float) clamp(o.off + by, hand > 0 ? -STAY_TOWARDS : -STAY, hand > 0 ? STAY : STAY_TOWARDS);
        // how fast the orb comes along, in degrees per tick
        float spin = (o.speed > WALKS ? by : by - (o.off - before)) / ticks;
        float lead = spin * hand < -3 ? spin * (float) clamp(1.5 + p.getPing() / 50.0, 1.5, 6) : 0;
        o.lead = Math.abs(lead) > Math.abs(o.lead) ? (float) clamp(lead, -65, 65) : o.lead * 0.5f + lead * 0.5f;
    }

    /** From one direction to another, in degrees: -180 to 180. */
    private static float between(float from, float to) {
        return ((to - from) % 360 + 540) % 360 - 180;
    }

    /** True if the player's own orb belongs somewhere else than where it was sent. */
    private static boolean moved(Beside o, Pose f) {
        return Float.isNaN(o.sentSide) || Math.abs(between(o.sentSide, o.side() + o.lead + (float) Math.toDegrees(o.around) * -f.hand())) > 1.5f
                || Math.abs(f.out() * o.free - o.sentOut) + Math.abs(f.up() - o.sentUp) > 0.03;
    }

    /** True if this player's orb leaves light behind it: a part of the light around them, which they can turn off (/power particles). */
    private boolean streams(Player p) {
        return plugin.displays().load() < 2 && plugin.powers().particles(p);
    }

    /** True if both orbs are still there. (How far away they are doesn't matter: see follow and ride.) */
    private static boolean there(Beside o, Location feet) {
        for (ItemDisplay d : o.displays) if (!d.isValid() || !d.getWorld().equals(feet.getWorld())) return false;
        return true;
    }

    /**
     * What everybody else sees goes where the player goes. A game doesn't show another player where the server says, but glides them
     * there in 3 steps, and a display in as many as it is told to: with 3 (WITH_THEM) the two always move the same way, so the orb stays at
     * the shoulder however fast they are. (No guess where they will be next: that is what made it shake until 2.7.0.)
     */
    private static void follow(Beside o, Location feet, Pose f) {
        Location to = around(feet, rest(o, f, o.side()));
        if (o.at != null && o.at.getWorld() == to.getWorld() && o.at.distanceSquared(to) < 1e-6) return;
        o.shared.teleport(to);
        o.at = to;
    }

    /**
     * The orb that the player themself sees rides them in their own game. For the server it only has to be somewhere close. Their game is
     * told now and then that it rides them, and at once after something changed.
     */
    private void ride(Player p, Beside o, Location base, long tick) {
        boolean rides = rides(p);
        double mx = base.getX() - o.base.getX();
        double mz = base.getZ() - o.base.getZ();
        if (!rides || mx * mx + mz * mz > 16 || Math.abs(base.getY() - o.base.getY()) > 4) {
            o.own.teleport(base);
            o.base = base;
        }
        if (!rides || o.seat <= 0 && (tick + o.phase) % 15 != 0) return;
        if (o.seat > 0) o.seat--;
        if (plugin.particleView().active(p)) return;
        try {
            // (nobody else hears of it: Minecraft doesn't show the name of a player whom something rides)
            riding.sit(p, List.of(o.own), List.of(p));
        } catch (ReflectiveOperationException | RuntimeException ex) {
            plugin.getLogger().log(Level.WARNING, "The orb that players see of themselves can't ride them, so it is moved after them instead", ex);
            riding = null;
        }
    }

    /** Somebody begins to see an orb. If it is their own, their game has to hear that it rides them (PlayerListener). */
    public void seenBy(Player who, Entity e) {
        Displays.Look look = plugin.displays().look(e);
        if (look != null && look.rides() == who && orbs.get(who.getUniqueId()) instanceof Beside o) o.seat = Math.max(o.seat, 3);
    }

    /**
     * The player sees their own one and not the other one. A server forgets what it was told about that as soon as an orb gets into a part of the
     * world that nobody has seen for a while, like after a /home far away (2.11.3): from then on they saw the other one, which comes after them.
     */
    private void tell(Player p, Beside o) {
        if (!p.canSee(o.own)) p.showEntity(plugin, o.own);
        if (p.canSee(o.shared)) p.hideEntity(plugin, o.shared);
    }

    /** The orb must not give away a player who is invisible or vanished: whoever can't see them doesn't see it either. */
    private void hide(Player p, Beside o) {
        boolean invisible = p.hasPotionEffect(PotionEffectType.INVISIBILITY);
        if (invisible != o.invisible) {
            o.invisible = invisible;
            o.shared.setVisibleByDefault(!invisible);
            // (this makes the server forget from whom it was hidden)
            o.unseen.clear();
            tell(p, o);
        }
        for (Player other : Bukkit.getOnlinePlayers()) {
            if (other == p) continue;
            boolean sees = other.canSee(p) && !plugin.combat().hidden(p);
            if (!sees && (o.unseen.add(other.getUniqueId()) | other.canSee(o.shared))) other.hideEntity(plugin, o.shared);
            else if (sees && o.unseen.remove(other.getUniqueId())) other.showEntity(plugin, o.shared);
        }
    }

    /**
     * How much room there is for the orb. With a wall at the player's side it goes around their back, so it is never in the wall, in them or
     * in front of their eyes; where there is no room behind them either it comes closer and gets smaller.
     * @param now it goes there at once (it is new), and not in a few steps
     */
    private static void room(Beside o, Location feet, Pose f, boolean now) {
        Location from = feet.clone().add(0, f.up(), 0);
        double around = -1, free = 0, small = SMALLER[SMALLER.length - 1][0];
        search:
        for (double[] s : SMALLER) {
            for (double a : s[0] == 1 ? AROUND : BEHIND) {
                // (it only comes back when there is a little more room than it needs, so it doesn't go to and fro along a wall)
                double least = s[1] + (Math.abs(a) < o.around - 0.1 && s[0] == 1 || s[0] > o.small ? 0.1 : 0);
                double can = free(from, way(o.side(), f, a), HALF * f.size() * s[0], least);
                if (can < least) continue;
                around = a;
                free = can;
                small = s[0];
                break search;
            }
        }
        if (around < -0.5) {
            // hardly any room at all, like close to the corner of a hole: as far behind them as it gets
            for (double a : BEHIND) {
                double can = free(from, way(o.side(), f, a), HALF * f.size() * small, 0);
                if (can <= free + 0.02) continue;
                around = a;
                free = can;
            }
            around = around < -0.5 ? 1.28 : around;
        }
        o.small = small;
        if (now || Math.abs(around - o.around) < 0.01) {
            o.around = around;
        } else {
            o.around += (around - o.around) * 0.35;
            // (on its way around them there may be less)
            free = Math.min(free, free(from, way(o.side(), f, o.around), HALF * f.size() * small, 0));
        }
        // (out of a wall at once, and back out to its place in a few steps)
        o.free = now ? free : Math.min(free, o.free + 0.12);
        o.easing = o.around != around || o.free < free - 1e-6;
    }

    /**
     * From the player's middle to the orb's place, in the world.
     * @param side the way their body looks, in degrees
     * @param around how far around their back it is, in radians
     */
    private static org.bukkit.util.Vector way(float side, Pose f, double around) {
        double far = Math.hypot(f.out(), f.front());
        // from their front to the left, and on to their back
        double angle = Math.atan2(f.out(), f.front()) + around;
        double left = f.hand() * far * Math.sin(angle);
        double front = far * Math.cos(angle);
        double a = Math.toRadians(side);
        return new org.bukkit.util.Vector(left * Math.cos(a) - front * Math.sin(a), 0, left * Math.sin(a) + front * Math.cos(a));
    }

    /**
     * How much of this way an orb can go until it touches a wall, 0 to 1.
     * @param half half as wide as it is, in blocks
     * @param least less than that is as good as nothing (0)
     */
    private static double free(Location from, org.bukkit.util.Vector way, double half, double least) {
        double length = way.length();
        World w = from.getWorld();
        if (length < 1e-3 || w == null) return 1;
        org.bukkit.util.RayTraceResult hit = w.rayTraceBlocks(from, way, length + half, org.bukkit.FluidCollisionMode.NEVER, true);
        double free = hit == null ? 1 : Math.min(1, (hit.getHitPosition().distance(from.toVector()) - half) / length);
        // (a wall it goes along is beside it, not in its way)
        for (; free > 0 && free >= least; free -= 0.1) {
            double x = from.getX() + way.getX() * free, z = from.getZ() + way.getZ() * free;
            if (open(w, x + half, from.getY(), z) && open(w, x - half, from.getY(), z) && open(w, x, from.getY(), z + half) && open(w, x, from.getY(), z - half)) return free;
        }
        return 0;
    }

    private static boolean open(World w, double x, double y, double z) {
        return w.getBlockAt((int) Math.floor(x), (int) Math.floor(y), (int) Math.floor(z)).isPassable();
    }

    /**
     * Where the orb belongs right now: lower while the player sneaks, swims or flies with an elytra. It is as big compared with them as always:
     * a giant (True Form) has a big one, and somebody who was shrunk (Shrinking Brew) a small one.
     */
    private Pose pose(Player p, boolean react) {
        double big = clamp(p.getWidth() / 0.6, 0.2, 4), out = big * (p.isSneaking() ? 0.85 : 1);
        return new Pose(hand(), distance() * out, FRONT * out, height() * p.getHeight() / 1.8, (float) (size() * big), react);
    }

    /**
     * Makes the orb for a player's side.
     * @param again the one it takes the place of, or null if it is new: then it flies out of the player, and shows its face to them if they
     *              look at themselves (F5)
     */
    private Beside appear(Player p, Power power, Location feet, Location base, float yaw, Beside again, long tick, Pose f) {
        Quaternionf turned = again != null ? again.turned
                : new Quaternionf().rotateY((float) Math.toRadians(180 - yaw)).mul(facing(power, f.hand()));
        Vector3f middle = new Vector3f(0f, (float) (p.getHeight() * -0.45), 0f);
        ItemDisplay own = speck(base, power, turned, middle);
        ItemDisplay shared = speck(base, power, turned, middle);
        for (ItemDisplay d : new ItemDisplay[]{shared, own}) {
            d.setTeleportDuration(Displays.WITH_THEM);
            plugin.displays().rides(d, p);
        }
        // the player doesn't see the first one, and nobody but the player sees the second one
        p.hideEntity(plugin, shared);
        own.setVisibleByDefault(false);
        p.showEntity(plugin, own);
        Beside o = new Beside(power, shared, own, turned, base, again == null ? tick : tick - BIRTH - 1, Math.floorMod(p.getUniqueId().hashCode(), 10));
        orbs.put(p.getUniqueId(), o);
        o.look = yaw;
        room(o, feet, f, true);
        follow(o, feet, f);
        if (again == null) {
            // (it is at its place already, so it has to come out of the player from there)
            send(shared, new Vector3f(0f, (float) p.getHeight() * 0.55f, 0f).sub(rest(o, f, o.side())), turned, 0.001f, 0);
            return o;
        }
        System.arraycopy(again.charge, 0, o.charge, 0, again.charge.length);
        System.arraycopy(again.readyAt, 0, o.readyAt, 0, again.readyAt.length);
        System.arraycopy(again.wokeAt, 0, o.wokeAt, 0, again.wokeAt.length);
        o.kills = again.kills;
        o.flareAt = again.flareAt;
        o.ultFlare = again.ultFlare;
        shape(p, o, tick, 1, f);
        return o;
    }

    /** Where the orb is while nothing happens, from the player's feet, in the world. */
    private static Vector3f rest(Beside o, Pose f, float side) {
        org.bukkit.util.Vector way = way(side, f, o.around).multiply(o.free);
        return new Vector3f((float) way.getX(), (float) f.up(), (float) way.getZ());
    }

    /** Where it is at run t, from the player's feet, in the world: it bobs up and down a little, and a cast throws it forward. */
    private static Vector3f place(Beside o, double t, Pose f, float side) {
        return rest(o, f, side).add(stir(o, t));
    }

    /** What moves it from where it rests, at run t. */
    private static Vector3f stir(Beside o, double t) {
        double flare = flare(o, t);
        double front = (o.ultFlare ? 0.55 : 0.3) * flare;
        double a = Math.toRadians(o.side());
        return new Vector3f((float) (-front * Math.sin(a)), (float) (0.05 * Math.sin(t * 0.21) + (o.ultFlare ? 0.25 : 0.05) * flare), (float) (front * Math.cos(a)));
    }

    /** Such a place next to a player (see place). */
    private static Location around(Location feet, Vector3f v) {
        return new Location(feet.getWorld(), feet.getX() + v.x, feet.getY() + v.y, feet.getZ() + v.z);
    }

    /**
     * How an orb is turned next to its player. The front of every design (sounds/orbs.html) points forward by itself. These
     * three are drawn from the side, so they get a quarter turn: the lamp's spout, the wave and the
     * hammer's head point forward. (The preview on that page has the same turns: Worn.facing.) The orbs of abilities get
     * them too (Displays.facing).
     */
    static Quaternionf facing(Power power, int hand) {
        float quarter = (float) (Math.PI / 2);
        return switch (power) {
            case DJINN, TORRENT -> new Quaternionf().rotateY(-quarter);
            // the side with the rune points away from the player
            case ODINSON -> new Quaternionf().rotateY(quarter * hand);
            default -> new Quaternionf();
        };
    }

    /** How big an orb is at run t compared to its usual size. */
    private static double grow(Beside o, double t, Pose f) {
        double grow = (1 + (o.ultFlare ? 0.5 : 0.25) * flare(o, t)) * talking(o, t) * o.small;
        return f.react() ? grow * popped(t, latest(o.readyAt), latest(o.wokeAt)) : grow;
    }

    /** Gives both orbs their shape at run t and lets every game glide them there over `ticks` ticks. */
    private void shape(Player p, Beside o, double t, int ticks, Pose f) {
        send(o.shared, stir(o, t), o.turned, (float) (f.size() * grow(o, t, f)), ticks);
        shapeOwn(p, o, t, ticks, f);
        boolean glow = orbGlow();
        Color outline = o.power.theme().rawPrimary();
        for (ItemDisplay d : o.displays) {
            if (glow != o.glowing) d.setGlowing(glow);
            if (glow && outline.asRGB() != o.glowRgb) d.setGlowColorOverride(outline);
        }
        o.glowing = glow;
        if (glow) o.glowRgb = outline.asRGB();
    }

    /** The same for the player's own one, which rides on top of their head: all of its place is a part of its shape. */
    private static void shapeOwn(Player p, Beside o, double t, int ticks, Pose f) {
        o.sentSide = o.side() + o.lead + (float) Math.toDegrees(o.around) * -f.hand();
        o.sentOut = f.out() * o.free;
        o.sentUp = f.up();
        o.sentSize = f.size() * o.small;
        Vector3f at = place(o, t, f, o.side() + o.lead);
        at.y -= (float) p.getHeight();
        send(o.own, at, o.turned, (float) (f.size() * grow(o, t, f)), ticks);
    }

    private static void send(ItemDisplay d, Vector3f at, Quaternionf turned, float scale, int ticks) {
        d.setInterpolationDelay(0);
        d.setInterpolationDuration(ticks);
        d.setTransformation(new Transformation(at, turned, new Vector3f(scale, scale, scale), new Quaternionf()));
    }

    /** The last of these runs. */
    private static long latest(long[] runs) {
        long last = LONG_AGO;
        for (long run : runs) last = Math.max(last, run);
        return last;
    }

    /**
     * A player casts an ability: the orb at their side flies forward for a moment.
     * @return false if they have no orb at their side (it is hidden or turned off, or orbs circle them instead)
     */
    public boolean cast(Player p, boolean ultimate) {
        if (!(orbs.get(p.getUniqueId()) instanceof Beside o)) return false;
        startFlare(o, o.run + 1, ultimate);
        return true;
    }

    /** Where the orb at a player's side is right now for everybody else, or null if they have none (see cast). */
    public Location orbAt(Player p) {
        if (!(orbs.get(p.getUniqueId()) instanceof Beside o) || o.pose == null || o.invisible) return null;
        return around(p.getLocation(), place(o, o.run, o.pose, o.side()));
    }

    // ------------------------------------------------------------------ orbs that circle the player (vfx.aura-orb-style: circle)

    /** Ticks between two follows of the player (every other run). The client glides circling orbs over them. */
    private static final int FOLLOW_TICKS = 4;

    /** Circling orbs are sent to where the player will be this many ticks later if they keep going, so they keep up. */
    private static final double CIRCLE_LEAD = 3.0;

    /** The orbs that circle one player. */
    private static final class Circle extends State {
        final Orbit orbit;
        /** Where the orbs were last sent (where the player was heading): they are only sent again when that changes. */
        Location anchor;
        /** The player's feet at the last follow, to tell how fast they move. */
        Location last;
        /** Per orb: how far it has turned around itself, the run that was for, and what glow it was last sent. */
        final float[] turn;
        final double[] turnedAt;
        final boolean[] glowing;
        final int[] glowRgb;

        Circle(Power power, List<ItemDisplay> displays, Location feet, long born) {
            super(power, displays, born);
            this.orbit = Orbit.of(power);
            this.anchor = feet;
            this.last = feet;
            int n = displays.size();
            turn = new float[n];
            turnedAt = new double[n];
            glowing = new boolean[n];
            glowRgb = new int[n];
            for (int i = 0; i < n; i++) {
                turn[i] = i;
                turnedAt[i] = born;
                glowing[i] = displays.get(i).isGlowing();
                glowRgb[i] = glowing[i] ? power.theme().rawPrimary().asRGB() : -1;
            }
        }
    }

    /** What is the same for every circling orb of one player in one run. */
    private record Frame(double dist, double height, double center, float size, boolean sneaking, boolean react,
                         boolean glow) {}

    /** One run of the orbs that circle a player. */
    private void tickCircle(Player p, Power power, long tick) {
        Location feet = p.getLocation();
        feet.setYaw(0f);
        feet.setPitch(0f);
        int count = count();
        Circle o;
        if (orbs.get(p.getUniqueId()) instanceof Circle c && c.power == power && c.displays.size() == count && !broken(c, feet)) {
            o = c;
        } else {
            remove(p);
            o = appear(p, power, count, feet, tick);
        }
        boolean react = react();
        // the orbs circle the middle of the body: lower while sneaking, swimming or flying with an elytra
        double height = p.getHeight();
        Frame f = new Frame(distance(), height, height * 0.55, size(), p.isSneaking(), react, orbGlow());
        // every 4 ticks (every other run): after the player, and a look at their abilities. Every move is sent to every
        // player nearby, so following every 2 ticks was a big part of the lag where many players stand together.
        if (tick % 2 == 0) follow(o, feet);
        if (tick % 2 == 0 || o.charge[0] == null) readCharges(p, power, o, tick, react);

        int load = plugin.displays().load();
        Theme t = power.theme();
        List<ItemDisplay> list = o.displays;
        int n = list.size();
        // runs between two steps of one orb (twice as long while the server is busy, see Displays.load)
        int step = o.orbit.step() * (load >= 1 ? 2 : 1);
        boolean birth = tick == o.born + 1;
        boolean flyingOut = tick <= o.born + BIRTH;
        // while the player runs or flies, every orb alike leaves a stream of light behind (none while the server is
        // overloaded)
        boolean trails = !flyingOut && o.speed > 0.15 && streams(p);
        int trailEvery = o.speed > 0.35 ? 3 : 6;
        if (o.orbit == Orbit.VOID) trailEvery = Math.max(2, trailEvery / 2);
        for (int i = 0; i < n; i++) {
            ItemDisplay d = list.get(i);
            int s = slotOf(i) - 1;
            double target;
            int ticks;
            if (birth) {
                // out of the middle of the player to their places
                target = tick + BIRTH;
                ticks = BIRTH * 2;
            } else if (flyingOut) {
                target = -1;
                ticks = 0;
            } else if (o.flareAt == tick || (react && (o.readyAt[s] == tick || o.wokeAt[s] == tick))) {
                // a cast, or its ability is ready again: at once
                target = tick + 1.5;
                ticks = 3;
            } else if ((tick + i) % step == 0) {
                // the next step of its flight: the client glides it there until the step after
                target = tick + step;
                ticks = step * 2;
            } else {
                target = -1;
                ticks = 0;
            }
            if (target >= 0) fly(o, d, i, n, target, ticks, f, t);
            if (react && o.readyAt[s] == tick && !flyingOut) {
                Vector3f at = flight(o, i, n, tick + 1.5, f);
                if (plugin.powers().particles(p)) burst(feet.clone().add(at.x, at.y, at.z), t, o.wokeAt[s] == tick);
            }
            if (trails && (tick + i) % trailEvery == 0) {
                Vector3f at = flight(o, i, n, tick, f);
                plugin.displays().sprite(t, feet.clone().add(at.x, at.y, at.z), i % 2 == 0 ? t.primary() : t.accent(), 170,
                        0.12f, 8);
            }
        }
    }

    /**
     * Sends circling orbs after the player: to where they will be CIRCLE_LEAD ticks from now if they keep going (their speed
     * over the last 4 ticks), so the orbs arrive together with them instead of trailing behind.
     */
    private static void follow(Circle o, Location feet) {
        double vx = (feet.getX() - o.last.getX()) / FOLLOW_TICKS;
        double vy = (feet.getY() - o.last.getY()) / FOLLOW_TICKS;
        double vz = (feet.getZ() - o.last.getZ()) / FOLLOW_TICKS;
        o.last = feet.clone();
        double flat = Math.sqrt(vx * vx + vz * vz);
        // more than 3 blocks a tick is a teleport, not a run: no guessing then
        if (flat > 3 || Math.abs(vy) > 3) {
            vx = 0;
            vy = 0;
            vz = 0;
            flat = 0;
        }
        o.speed = flat;
        // up and down only a little (a jump turns around fast)
        Location to = feet.clone().add(clamp(vx * CIRCLE_LEAD, -4, 4), clamp(vy * 1.5, -0.6, 0.6),
                clamp(vz * CIRCLE_LEAD, -4, 4));
        if (o.anchor.distanceSquared(to) < 1.0E-4) return;
        o.anchor = to;
        for (ItemDisplay d : o.displays) d.teleport(to);
    }

    /** How far casts have whirled circling orbs further around by run t: each cast adds a turn that eases in. */
    private static double whirl(State o, double t) {
        double u = clamp((t - o.flareAt) / (o.ultFlare ? ULT_FLARE : FLARE), 0, 1);
        return o.whirled + (o.ultFlare ? 2.4 : 0.9) * (1 - (1 - u) * (1 - u));
    }

    /**
     * Gives circling orb i its shape at run `target` and lets the client glide it there over `ticks` ticks. 1.45.4: every
     * orb looks the same whatever its ability does: the same size, path, pace and full light (and with vfx.aura-orb-glow
     * the same glow).
     */
    private static void fly(Circle o, ItemDisplay d, int i, int n, double target, int ticks, Frame f, Theme t) {
        // it turns around itself, every orb at the same pace
        double rate = 0.2;
        o.turn[i] += (float) (rate * Math.max(0, target - o.turnedAt[i]));
        o.turnedAt[i] = target;
        Quaternionf rot = new Quaternionf().rotateY(o.turn[i]).rotateX((float) (0.3 * Math.sin(target * 0.1 + i)));
        // gently breathing, with a short pop when its ability is ready again
        int s = slotOf(i) - 1;
        double grow = 1 + 0.04 * Math.sin(target * 0.2 + i);
        if (f.react()) grow *= popped(target, o.readyAt[s], o.wokeAt[s]);
        float scale = (float) (f.size() * grow);
        d.setInterpolationDelay(0);
        d.setInterpolationDuration(ticks);
        d.setTransformation(new Transformation(flight(o, i, n, target, f), rot, new Vector3f(scale, scale, scale),
                new Quaternionf()));
        boolean glow = f.glow();
        if (glow != o.glowing[i]) {
            d.setGlowing(glow);
            o.glowing[i] = glow;
        }
        if (glow) {
            Color color = t.rawPrimary();
            int rgb = color.asRGB();
            if (rgb != o.glowRgb[i]) {
                d.setGlowColorOverride(color);
                o.glowRgb[i] = rgb;
            }
        }
    }

    /**
     * Where circling orb i is at run t, from the player's feet: its power's pattern, a cast's flare and sneaking (tucked
     * in). 1.45.4: every orb stays on the pattern whatever its ability does.
     */
    private static Vector3f flight(Circle o, int i, int n, double t, Frame f) {
        Vector3f at = o.orbit.at(i, n, t, f.dist(), f.height(), whirl(o, t));
        double flare = flare(o, t);
        double out = (f.sneaking() ? 0.78 : 1.0) * (1 + (o.ultFlare ? 0.85 : 0.5) * flare);
        double y = at.y + (o.ultFlare ? 0.75 : 0.12) * flare;
        return new Vector3f((float) (at.x * out), (float) (f.center() + y), (float) (at.z * out));
    }

    /** The ability circling orb i stands for: 1, 2, 3 (the ultimate), then again. */
    private static int slotOf(int i) {
        return i % Power.SLOTS + 1;
    }

    /** Makes the orbs that circle a player. */
    private Circle appear(Player p, Power power, int count, Location feet, long tick) {
        List<ItemDisplay> list = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            ItemDisplay d = speck(feet, power, new Quaternionf(), new Vector3f(0f, (float) p.getHeight() * 0.55f, 0f));
            d.setTeleportDuration(FOLLOW_TICKS);
            list.add(d);
        }
        Circle o = new Circle(power, list, feet.clone(), tick);
        orbs.put(p.getUniqueId(), o);
        return o;
    }
}
