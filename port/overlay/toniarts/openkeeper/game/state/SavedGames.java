package toniarts.openkeeper.game.state;

import com.jme3.app.state.AbstractAppState;
import com.jme3.app.state.AppStateManager;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import com.jme3.renderer.Camera;
import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.lang.reflect.Proxy;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.FormatStyle;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.Consumer;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;
import okandroid.app.AppDirs;
import okandroid.log.Logger;
import okandroid.log.Logs;
import okandroid.save.Externals;
import okandroid.save.GraphReader;
import okandroid.save.GraphWriter;
import toniarts.openkeeper.Main;
import toniarts.openkeeper.game.data.CampaignLevel;
import toniarts.openkeeper.game.data.Keeper;
import toniarts.openkeeper.game.listener.MapListener;
import toniarts.openkeeper.game.listener.PlayerActionListener;
import toniarts.openkeeper.game.listener.SpecialListener;
import toniarts.openkeeper.game.state.loop.GameLoopManager;
import toniarts.openkeeper.game.state.session.GameSessionServerService;
import toniarts.openkeeper.game.state.session.LocalGameSession;
import toniarts.openkeeper.tools.convert.map.AI;
import toniarts.openkeeper.tools.convert.map.IKwdFile;
import toniarts.openkeeper.tools.convert.map.KwdFile;
import toniarts.openkeeper.view.PossessionInteractionState;
import toniarts.openkeeper.view.fogofwar.FogOfWarController;

/**
 * Saves the running level and starts one from a save. The dungeon itself is all in the game's server part. The part
 * that shows it builds itself up from that, only the explored map and the camera are its own.
 */
public final class SavedGames {

    /** A player at the start of a level */
    public record Who(short id, boolean ai, String type) {
    }

    /**
     * What a save starts with.
     *
     * @param level the level's file, without folder and ending
     * @param type the kind of campaign level, empty for others
     */
    public record Info(File file, String title, long time, int playedSeconds, String level, String type, int number, String variation,
            List<Who> players) {
    }

    /** The save that the starting level is made from */
    private record Loading(byte[] server, byte[] fog, Vector3f location, Quaternion rotation) {
    }

    private static final int MAGIC = 0x4F4B5347;
    private static final int FORMAT = 1;
    private static final int MAX_NAME = 60;
    private static final Set<String> LOOSE = Set.of("com.simsilica.es.base.DefaultEntityData#entitySets",
            "com.simsilica.es.base.DefaultEntityData#entityListeners");
    private static final Set<String> KEPT = Set.of("toniarts.openkeeper.game.logic.GameLogicManager#updatables");

    private static volatile boolean busy;
    /** One part of the game after the other takes its share */
    private static volatile Loading loading;

    private SavedGames() {
    }

    /** While it saves or loads the level must stay paused, and stay at all */
    public static boolean isBusy() {
        return busy;
    }

    private static void log(Logger.Level level, String message, Throwable e) {
        Logs.write(level, "SavedGames", message, e);
    }

    private static File folder() {
        return new File(AppDirs.home(), "saves");
    }

    /** All saves, the latest first */
    public static List<Info> list() {
        List<Info> all = new ArrayList<>();
        File[] files = folder().listFiles((d, name) -> name.endsWith(".save"));
        for (File file : files == null ? new File[0] : files) {
            try (DataInputStream in = new DataInputStream(new BufferedInputStream(new FileInputStream(file)))) {
                all.add(readInfo(file, in));
            } catch (IOException | RuntimeException e) {
                log(Logger.Level.WARNING, "Can't read " + file.getName(), e);
            }
        }
        all.sort(Comparator.comparingLong(Info::time).reversed());
        return all;
    }

    /** With plain letters and spaces only, for the game's own fonts */
    public static String date(Info info) {
        return DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT)
                .withLocale(new Locale("en", Locale.getDefault().getCountry()))
                .format(Instant.ofEpochMilli(info.time).atZone(ZoneId.systemDefault())).replaceAll("[\\h]", " ");
    }

    public static String played(Info info) {
        return String.format(Locale.ROOT, "%d:%02d:%02d", info.playedSeconds / 3600, info.playedSeconds / 60 % 60, info.playedSeconds % 60);
    }

    // Saving

    /** Whether there is a level to save. Not one over the network, the others would have to load it, too */
    public static boolean canSave(Main app) {
        GameServerState server = app.getStateManager().getState(GameServerState.class);
        PlayerState player = app.getStateManager().getState(PlayerState.class);
        return server != null && player != null && player.isPaused() && !isPossessing(app) && server.gameService instanceof LocalGameSession && server.game != null;
    }

    /** The creature would stay possessed in the save, with nobody in it */
    public static boolean isPossessing(Main app) {
        PossessionInteractionState possession = app.getStateManager().getState(PossessionInteractionState.class);
        return possession != null && possession.isEnabled();
    }

    /** A name for a save of the running level that no other has */
    public static String suggestName(Main app) {
        GameServerState server = app.getStateManager().getState(GameServerState.class);
        if (server == null) {
            return "";
        }
        String name = cleanName(title(server.kwdFile, server.levelObject));
        List<String> taken = list().stream().map(Info::title).toList();
        String free = name;
        for (int i = 2; taken.contains(free); i++) {
            free = name + " (" + i + ")";
        }
        return free;
    }

    /** Leaves out what means something special to the game's interface */
    public static String cleanName(String name) {
        String clean = name.replaceAll("[\\p{Cntrl}$\\\\{}#]", " ").strip();
        return clean.length() > MAX_NAME ? clean.substring(0, MAX_NAME).strip() : clean;
    }

    public static boolean delete(Info info) {
        boolean deleted = info.file.delete();
        log(Logger.Level.INFO, (deleted ? "Deleted " : "Could not delete ") + info.file.getName(), null);
        return deleted;
    }

    /**
     * Saves the paused level. Call from the render thread.
     *
     * @param name what the player calls it
     * @param replace the save to replace, or null
     * @param done gets null or what went wrong, from any thread
     */
    public static void save(Main app, String name, File replace, Consumer<Throwable> done) {
        if (busy) {
            return;
        }
        busy = true;
        try {
            AppStateManager states = app.getStateManager();
            GameServerState server = states.getState(GameServerState.class);
            byte[] fog = saveFog(states.getState(GameClientState.class));
            Vector3f location = app.getCamera().getLocation().clone();
            Quaternion rotation = app.getCamera().getRotation().clone();
            new Thread(null, () -> {
                Throwable problem = null;
                try {
                    write(server, name, replace, fog, location, rotation);
                } catch (Exception | LinkageError | OutOfMemoryError | StackOverflowError e) {
                    log(Logger.Level.ERROR, "Could not save", e);
                    problem = e;
                }
                busy = false;
                done.accept(problem);
            }, "Save", 8L * 1024 * 1024).start();
        } catch (IOException | ReflectiveOperationException | RuntimeException e) {
            log(Logger.Level.ERROR, "Could not save", e);
            busy = false;
            done.accept(e);
        }
    }

    private static byte[] saveFog(GameClientState client) throws IOException, ReflectiveOperationException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (DataOutputStream out = new DataOutputStream(new GZIPOutputStream(bytes))) {
            new GraphWriter(new Externals(), Set.of()).write(((FogOfWarController) client.getFogOfWarInformation()).getSavedParts(), out);
        }
        return bytes.toByteArray();
    }

    private static void write(GameServerState server, String name, File replace, byte[] fog, Vector3f location, Quaternion rotation)
            throws IOException, ReflectiveOperationException, InterruptedException {
        long start = System.nanoTime();
        server.game.settle();
        byte[] dungeon = write(server.game, server.kwdFile, server.gameService, server);

        folder().mkdirs();
        long now = System.currentTimeMillis();
        File file = replace != null ? replace : new File(folder(), now + ".save");
        File part = new File(folder(), "part");
        try (FileOutputStream raw = new FileOutputStream(part)) {
            DataOutputStream out = new DataOutputStream(new BufferedOutputStream(raw));
            CampaignLevel level = server.levelObject;
            out.writeInt(MAGIC);
            out.writeInt(FORMAT);
            out.writeUTF(name);
            out.writeLong(now);
            out.writeInt((int) server.game.getGameController().getGameTimer().getGameTime());
            out.writeUTF(((KwdFile) server.kwdFile).getFileName());
            out.writeUTF(level == null ? "" : level.getType().name());
            out.writeInt(level == null ? 0 : level.getLevel());
            out.writeUTF(level == null ? "" : level.getVariation());
            out.writeInt(server.startPlayers.size());
            for (Who who : server.startPlayers) {
                out.writeShort(who.id);
                out.writeBoolean(who.ai);
                out.writeUTF(who.type);
            }
            for (float f : new float[]{location.x, location.y, location.z, rotation.getX(), rotation.getY(), rotation.getZ(), rotation.getW()}) {
                out.writeFloat(f);
            }
            out.writeInt(fog.length);
            out.write(fog);
            out.writeInt(dungeon.length);
            out.write(dungeon);
            out.flush();
            raw.getFD().sync();
        }
        if (!part.renameTo(file)) {
            throw new IOException("Could not write " + file.getName());
        }
        log(Logger.Level.INFO, "Saved " + file.getName() + ", " + file.length() / 1024 + " KB in " + (System.nanoTime() - start) / 1_000_000
                + " ms", null);
    }

    private static String title(IKwdFile kwdFile, CampaignLevel level) {
        String name = null;
        try {
            name = kwdFile.getGameLevel().getLevelName();
        } catch (RuntimeException e) {
            log(Logger.Level.INFO, "The level has no title: " + e, null);
        }
        if (level == null) {
            return name == null || name.isBlank() ? kwdFile.getGameLevel().getName() : name;
        }
        String number = level.getLevel() > 0 ? " " + level.getLevel() + level.getVariation() : "";
        return switch (level.getType()) {
            case Level -> "Level" + number;
            case MPD -> "My Pet Dungeon" + number;
            case Secret -> "Secret level" + number;
        } + (name == null || name.isBlank() ? "" : ": " + name);
    }

    /** The players as they join, before the level gives them anything */
    static List<Who> describe(List<Keeper> players) {
        List<Who> all = new ArrayList<>();
        if (players != null) {
            for (Keeper keeper : players) {
                all.add(new Who(keeper.getId(), keeper.isAi(), keeper.getAiType() == null ? "" : keeper.getAiType().name()));
            }
        }
        return List.copyOf(all);
    }

    private static Externals externals(IKwdFile kwdFile, GameSessionServerService service, GameServerState server)
            throws ReflectiveOperationException {
        Externals externals = new Externals();
        externals.add("session", service);
        if (server != null) {
            externals.add("player actions", server.playerActionListener);
            externals.add("specials", server.specialListener);
            externals.add("map", server.mapListener);
        } else {
            externals.add("player actions", nobody(PlayerActionListener.class));
            externals.add("specials", nobody(SpecialListener.class));
            externals.add("map", nobody(MapListener.class));
        }
        externals.addAll("level", kwdFile);
        return externals;
    }

    /** Stands in for a listener while nothing runs */
    private static Object nobody(Class<?> type) {
        return Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type}, (proxy, method, args) -> switch (method.getName()) {
            case "equals" -> proxy == args[0];
            case "hashCode" -> System.identityHashCode(proxy);
            case "toString" -> "nobody";
            default -> null;
        });
    }

    /** The dungeon alone */
    public static byte[] write(GameLoopManager game, IKwdFile kwdFile, GameSessionServerService service, GameServerState server)
            throws IOException, ReflectiveOperationException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        GraphWriter writer = new GraphWriter(externals(kwdFile, service, server), LOOSE);
        try (DataOutputStream out = new DataOutputStream(new BufferedOutputStream(new GZIPOutputStream(bytes), 65536))) {
            writer.write(game.getSavedParts(), out);
        }
        log(Logger.Level.INFO, "The dungeon has " + writer.size() + " objects", null);
        return bytes.toByteArray();
    }

    /** Makes a dungeon that has just been set up the saved one */
    public static void restore(byte[] dungeon, GameLoopManager game, IKwdFile kwdFile, GameSessionServerService service, GameServerState server)
            throws IOException, ReflectiveOperationException {
        long start = System.nanoTime();
        GraphReader reader = new GraphReader(externals(kwdFile, service, server), KEPT);
        try (DataInputStream in = new DataInputStream(new BufferedInputStream(new GZIPInputStream(new ByteArrayInputStream(dungeon)), 65536))) {
            reader.read(in);
        }
        reader.restore(game.getSavedParts());
        game.setRestored();
        // A newer build may need to know more about a job than the save has. The creatures look for another one then
        List<Object> incomplete = reader.incomplete();
        game.forgetTasks(incomplete);
        for (Object each : incomplete) {
            log(Logger.Level.INFO, "New since the save: " + each.getClass().getName(), null);
        }
        log(Logger.Level.INFO, "Restored " + reader.size() + " objects, " + reader.reused() + " of them in place, in "
                + (System.nanoTime() - start) / 1_000_000 + " ms", null);
    }

    // Loading

    private static Info readInfo(File file, DataInputStream in) throws IOException {
        if (in.readInt() != MAGIC || in.readInt() != FORMAT) {
            throw new IOException("Not a save of this version");
        }
        String title = in.readUTF();
        long time = in.readLong();
        int played = in.readInt();
        String level = in.readUTF();
        String type = in.readUTF();
        int number = in.readInt();
        String variation = in.readUTF();
        List<Who> players = new ArrayList<>();
        for (int count = in.readInt(); count > 0; count--) {
            players.add(new Who(in.readShort(), in.readBoolean(), in.readUTF()));
        }
        return new Info(file, title, time, played, level, type, number, variation, List.copyOf(players));
    }

    /**
     * Leaves whatever runs and starts a level from a save.
     *
     * @param done gets null or what went wrong, from another thread. If it went wrong nothing has changed
     */
    public static void load(Main app, File file, Consumer<Throwable> done) {
        if (busy) {
            return;
        }
        busy = true;
        new Thread(null, () -> {
            try {
                Info info;
                Loading saved;
                try (DataInputStream in = new DataInputStream(new BufferedInputStream(new FileInputStream(file)))) {
                    info = readInfo(file, in);
                    Vector3f location = new Vector3f(in.readFloat(), in.readFloat(), in.readFloat());
                    Quaternion rotation = new Quaternion(in.readFloat(), in.readFloat(), in.readFloat(), in.readFloat());
                    byte[] fog = bytes(in);
                    saved = new Loading(bytes(in), fog, location, rotation);
                }
                // On trial, as it is too late to turn back once the old level is gone
                tryOut(info, saved);

                IKwdFile kwdFile = KwdFile.load(info.level);
                app.enqueue(() -> {
                    busy = false;
                    start(app, info, saved, kwdFile);
                });
                done.accept(null);
            } catch (Exception | LinkageError | OutOfMemoryError | StackOverflowError e) {
                log(Logger.Level.ERROR, "Could not load " + file.getName(), e);
                busy = false;
                done.accept(e);
            }
        }, "Load", 8L * 1024 * 1024).start();
    }

    private static void tryOut(Info info, Loading saved) throws IOException, ReflectiveOperationException {
        IKwdFile level = KwdFile.load(info.level);
        LocalGameSession session = new LocalGameSession();
        GameLoopManager game = new GameLoopManager(level, session, keepers(info), !info.type.isEmpty());
        restore(saved.server, game, level, session, null);
    }

    private static byte[] bytes(DataInputStream in) throws IOException {
        int length = in.readInt();
        if (length < 0 || length > 500_000_000) {
            throw new IOException("The save is damaged");
        }
        byte[] bytes = new byte[length];
        in.readFully(bytes);
        return bytes;
    }

    /** Null means that the level brings them all, as campaign levels do */
    private static List<Keeper> keepers(Info info) {
        if (info.players.isEmpty()) {
            return null;
        }
        List<Keeper> keepers = new ArrayList<>();
        for (Who who : info.players) {
            Keeper keeper = new Keeper(who.ai, who.id);
            if (!who.type.isEmpty()) {
                keeper.setAiType(AI.AIType.valueOf(who.type));
            }
            keepers.add(keeper);
        }
        return keepers;
    }

    private static void start(Main app, Info info, Loading saved, IKwdFile kwdFile) {
        AppStateManager states = app.getStateManager();
        GameClientState running = states.getState(GameClientState.class);
        if (running != null) {
            PlayerState player = states.getState(PlayerState.class);
            EndGameState ended = states.getState(EndGameState.class);
            if (ended != null) {
                states.detach(ended);
            }
            running.detach();
            if (player != null) {
                states.detach(player);
            }
            app.getNifty().gotoScreen(IMainMenuScreenController.SCREEN_EMPTY_ID);
        }
        whenGone(app, () -> {
            loading = saved;
            CampaignLevel level = info.type.isEmpty() ? null
                    : new CampaignLevel(CampaignLevel.LevelType.valueOf(info.type), info.number, info.variation.isEmpty() ? null : info.variation);
            LocalGameSession.createSavedGame(kwdFile, keepers(info), states, app, level);
            MainMenuState mainMenu = states.getState(MainMenuState.class);
            if (mainMenu != null && mainMenu.isEnabled()) {
                mainMenu.setEnabled(false);
            }
        });
    }

    /** The old level takes some frames to clean up */
    private static void whenGone(Main app, Runnable then) {
        AppStateManager states = app.getStateManager();
        states.attach(new AbstractAppState() {
            private int quiet;

            @Override
            public void update(float tpf) {
                boolean gone = states.getState(GameClientState.class) == null && states.getState(GameServerState.class) == null
                        && states.getState(PlayerState.class) == null;
                quiet = gone ? quiet + 1 : 0;
                if (quiet == 3) {
                    states.detach(this);
                    then.run();
                }
            }
        });
    }

    /** A level is about to start the normal way */
    public static void forget() {
        loading = null;
    }

    static void restoreServer(GameServerState server) {
        Loading saved = loading;
        if (saved != null) {
            try {
                restore(saved.server, server.game, server.kwdFile, server.gameService, server);
                server.gameService.setSystemMessagesEnabled(server.game.getGameController().getLevelInfo().isSystemMessagesEnabled());
            } catch (IOException | ReflectiveOperationException e) {
                // It just worked on trial
                throw new IllegalStateException("Could not load the save", e);
            }
        }
    }

    public static void restoreFog(FogOfWarController fog) {
        Loading saved = loading;
        if (saved != null) {
            try (DataInputStream in = new DataInputStream(new GZIPInputStream(new ByteArrayInputStream(saved.fog)))) {
                GraphReader reader = new GraphReader(new Externals(), Set.of());
                reader.read(in);
                reader.restore(fog.getSavedParts());
                fog.setRestored();
            } catch (IOException | ReflectiveOperationException | RuntimeException e) {
                log(Logger.Level.WARNING, "The explored map could not be restored", e);
            }
        }
    }

    /** The last one to need the save */
    public static void restoreCamera(Camera camera) {
        Loading saved = loading;
        if (saved != null) {
            camera.setLocation(saved.location);
            camera.setRotation(saved.rotation);
            loading = null;
        }
    }
}
