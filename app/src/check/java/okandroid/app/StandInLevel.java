package okandroid.app;

import java.lang.reflect.Array;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.lang.reflect.ParameterizedType;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import javax.vecmath.Vector3f;
import com.jme3.math.Vector2f;
import toniarts.openkeeper.game.controller.ICreaturesController;
import toniarts.openkeeper.tools.convert.map.*;
import toniarts.openkeeper.tools.convert.map.Variable.*;
import toniarts.openkeeper.utils.Point;

/** A made up level with made up creatures and rooms, because the real ones can't be in a public repository. */
@SuppressWarnings({"unchecked", "rawtypes"})
public final class StandInLevel {

    public static final int SIZE = 40;
    static final short ROCK = 1;
    static final short DIRT = 2;
    static final short GOLD = 4;
    static final short PATH = 5;
    static final short CLAIMED = 11;
    static final short WALL = 12;
    static final short WATER = 7;
    static final short LAVA = 8;
    private static final int ROOM_TERRAIN = 20;
    private static final String[] ROOMS = {"", "Treasury", "Lair", "Portal", "Hatchery", "Dungeon Heart", "Library", "Training Room",
        "Wooden Bridge", "Guard Room", "Work Shop", "Prison", "Torture Chamber", "Temple", "Graveyard", "Casino", "Combat Pit"};

    private StandInLevel() {
    }

    public static IKwdFile create() throws ReflectiveOperationException {
        IKwdFile level = make(KwdFile.class);
        Map<Short, Terrain> terrains = new HashMap<>();
        terrain(terrains, ROCK, "Impenetrable Rock", Terrain.TerrainFlag.SOLID, Terrain.TerrainFlag.IMPENETRABLE);
        terrain(terrains, DIRT, "Dirt", Terrain.TerrainFlag.SOLID, Terrain.TerrainFlag.TAGGABLE);
        terrain(terrains, GOLD, "Gold", Terrain.TerrainFlag.SOLID, Terrain.TerrainFlag.TAGGABLE);
        terrain(terrains, PATH, "Dirt Path");
        terrain(terrains, CLAIMED, "Claimed Path", Terrain.TerrainFlag.OWNABLE);
        terrain(terrains, WALL, "Reinforced Wall", Terrain.TerrainFlag.SOLID, Terrain.TerrainFlag.OWNABLE, Terrain.TerrainFlag.TAGGABLE);
        terrain(terrains, WATER, "Water", Terrain.TerrainFlag.WATER);
        terrain(terrains, LAVA, "Lava", Terrain.TerrainFlag.LAVA);
        set(terrains.get(GOLD), "goldValue", 1000);
        set(terrains.get(DIRT), "destroyedTypeTerrainId", PATH);
        set(terrains.get(GOLD), "destroyedTypeTerrainId", PATH);
        set(terrains.get(WALL), "destroyedTypeTerrainId", PATH);
        set(terrains.get(PATH), "maxHealthTypeTerrainId", CLAIMED);
        set(terrains.get(DIRT), "maxHealthTypeTerrainId", WALL);

        Map<Short, Room> rooms = new HashMap<>();
        Map<Short, Room> roomsByTerrain = new HashMap<>();
        for (short id = 1; id < ROOMS.length; id++) {
            Room room = make(Room.class);
            short terrain = (short) (ROOM_TERRAIN + id);
            set(room, "name", ROOMS[id]);
            set(room, "roomId", id);
            set(room, "terrainId", terrain);
            set(room, "effects", new ArrayList<>(java.util.Collections.nCopies(8, 0)));
            set(room, "objects", new ArrayList<>(java.util.Collections.nCopies(8, (short) (id == 3 ? 0 : 20 + id))));
            set(room, "cost", 50);
            set(room, "researchTime", 100);
            set(room, "returnPercentage", (short) 50);
            set(room, "flags", EnumSet.of(Room.RoomFlag.BUILDABLE, Room.RoomFlag.PLACEABLE_ON_LAND));
            set(room, "tileConstruction", id == 5 ? Room.TileConstruction._5_BY_5_ROTATED : id == 3 ? Room.TileConstruction._3_BY_3
                    : id == 8 ? Room.TileConstruction.QUAD : id == 11 || id == 13 || id == 16 ? Room.TileConstruction.DOUBLE_QUAD : Room.TileConstruction.NORMAL);
            rooms.put(id, room);
            roomsByTerrain.put(terrain, room);
            terrain(terrains, terrain, ROOMS[id], Terrain.TerrainFlag.ROOM, Terrain.TerrainFlag.OWNABLE);
        }
        set(level, "terrainTiles", terrains);
        set(level, "rooms", rooms);
        set(level, "roomsByTerrainId", roomsByTerrain);

        Map<Short, GameObject> objects = new HashMap<>();
        for (short id = 1; id < 140; id++) {
            GameObject object = make(GameObject.class);
            set(object, "name", "Object " + id);
            set(object, "objectId", id);
            set(object, "hp", 100);
            set(object, "meshResource", make(ArtResource.class));
            List<ArtResource> more = (List) get(object, "additionalResources");
            for (int i = 0; i < 8; i++) {
                more.add(make(ArtResource.class));
            }
            EnumSet<GameObject.ObjectFlag> flags = EnumSet.noneOf(GameObject.ObjectFlag.class);
            switch (id) {
                case 1, 3 -> flags.add(GameObject.ObjectFlag.OBJECT_TYPE_GOLD);
                case 4 -> flags.add(GameObject.ObjectFlag.OBJECT_TYPE_SPELL_BOOK);
                case 9 -> flags.add(GameObject.ObjectFlag.OBJECT_TYPE_FOOD);
                case 130 -> flags.add(GameObject.ObjectFlag.OBJECT_TYPE_CRATE);
                default -> {
                }
            }
            set(object, "flags", flags);
            objects.put(id, object);
        }
        set(level, "objects", objects);

        Map<Short, Creature> creatures = new HashMap<>();
        for (short id = 1; id < 6; id++) {
            creatures.put(id, creature(id));
        }
        set(level, "creatures", creatures);
        set(level, "imp", creatures.get((short) 1));
        set(level, "dwarf", creatures.get((short) 2));

        Map<Short, KeeperSpell> keeperSpells = new HashMap<>();
        for (short id = 1; id < 12; id++) {
            KeeperSpell spell = make(KeeperSpell.class);
            set(spell, "name", "Keeper spell " + id);
            set(spell, "keeperSpellId", id);
            set(spell, "bonusRTime", 100);
            set(spell, "researchTime", 100);
            set(spell, "manaCost", 100);
            keeperSpells.put(id, spell);
        }
        set(level, "keeperSpells", keeperSpells);

        Map<Short, Door> doors = new HashMap<>();
        Map<Short, Trap> traps = new HashMap<>();
        Map<Short, Shot> shots = new HashMap<>();
        for (short id = 1; id < 4; id++) {
            Door door = make(Door.class);
            set(door, "name", "Door " + id);
            set(door, "doorId", id);
            set(door, "health", 500);
            set(door, "goldCost", 10);
            set(door, "manufToBuild", 20);
            set(door, "manufCrateObjectId", (short) 130);
            doors.put(id, door);
            Trap trap = make(Trap.class);
            set(trap, "name", "Trap " + id);
            set(trap, "trapId", id);
            set(trap, "health", 300);
            set(trap, "goldCost", 10);
            set(trap, "manufToBuild", 20);
            set(trap, "manufCrateObjectId", (short) 130);
            set(trap, "shotTypeId", (short) 1);
            traps.put(id, trap);
            Shot shot = make(Shot.class);
            set(shot, "name", "Shot " + id);
            set(shot, "shotId", id);
            set(shot, "health", 5);
            set(shot, "speed", 1f);
            shots.put(id, shot);
        }
        set(level, "doors", doors);
        set(level, "traps", traps);
        set(level, "shots", shots);

        Map<MiscVariable.MiscType, MiscVariable> variables = new HashMap<>();
        for (MiscVariable.MiscType type : MiscVariable.MiscType.values()) {
            MiscVariable variable = make(MiscVariable.class);
            set(variable, "variableId", type);
            set(variable, "value", type.name().contains("HEALTH") || type.name().contains("GOLD") ? 500f : 10f);
            variables.put(type, variable);
        }
        set(level, "variables", variables);
        Map<Integer, Map> statistics = new HashMap<>();
        for (int i = 0; i <= 11; i++) {
            Map<CreatureStats.StatType, CreatureStats> of = new HashMap<>();
            for (CreatureStats.StatType type : CreatureStats.StatType.values()) {
                CreatureStats stats = make(CreatureStats.class);
                set(stats, "statId", type);
                set(stats, "value", 100);
                set(stats, "level", i);
                of.put(type, stats);
            }
            statistics.put(i, of);
        }
        set(level, "creatureStatistics", statistics);

        Map<Short, Player> players = new HashMap<>();
        for (short id = 1; id < 5; id++) {
            Player player = make(Player.class);
            set(player, "playerId", id);
            set(player, "name", "Player " + id);
            set(player, "startingGold", id > 2 ? 5000 : 0);
            players.put(id, player);
        }
        set(level, "players", players);
        for (int player = 0; player < 5; player++) {
            Map<Integer, CreaturePool> pool = new HashMap<>();
            for (int id = 3; id < 6; id++) {
                CreaturePool of = make(CreaturePool.class);
                set(of, "creatureId", id);
                set(of, "value", 20);
                set(of, "playerId", player);
                pool.put(id, of);
            }
            ((Map) get(level, "creaturePools")).put(player, pool);
        }
        List<Availability> availabilities = (List) get(level, "availabilities");
        for (Availability.AvailabilityType type : Availability.AvailabilityType.values()) {
            for (int id = 1; id < 12; id++) {
                boolean has = switch (type.name()) {
                    case "CREATURE" -> creatures.containsKey((short) id);
                    case "ROOM", "SPELL" -> true;
                    case "DOOR", "TRAP" -> id < 4;
                    default -> false;
                };
                if (has) {
                    Availability availability = make(Availability.class);
                    set(availability, "type", type);
                    set(availability, "typeId", id);
                    set(availability, "value", id < 8 ? Availability.AvailabilityValue.AVAILABLE : Availability.AvailabilityValue.RESEARCHABLE);
                    availabilities.add(availability);
                }
            }
        }

        GameLevel game = make(GameLevel.class);
        set(game, "name", "Stand-in");
        set(game, "ticksPerSec", 4);
        set(level, "gameLevel", game);

        // Every second it counts a flag up, five times over
        Map<Integer, Trigger> triggers = (Map) get(level, "triggers");
        TriggerGeneric when = make(TriggerGeneric.class);
        set(when, "id", 1);
        set(when, "idChild", 2);
        set(when, "repeatTimes", (short) 255);
        set(when, "target", TriggerGeneric.TargetType.LEVEL_TIME);
        set(when, "targetValueComparison", TriggerGeneric.ComparisonType.GREATER_THAN);
        set(when, "data", new HashMap<>(Map.of("value", 1)));
        TriggerAction then = make(TriggerAction.class);
        set(then, "id", 2);
        set(then, "actionType", TriggerAction.ActionType.FLAG);
        set(then, "data", new HashMap<>(Map.of("flagId", (short) 7, "flag", (short) 0x12, "value", 1)));
        triggers.put(1, when);
        triggers.put(2, then);
        set(game, "triggerId", 1);

        map(level, terrains);
        things(level);
        return level;
    }

    /** Some of all that a player and an enemy could be up to. */
    public static void play(toniarts.openkeeper.game.state.loop.GameLoopManager game) {
        short me = 3;
        var world = game.getGameController().getGameWorldController();
        game.runPlayerAction(() -> {
            world.getMapController().selectTiles(new Vector2f(8, 17), new Vector2f(10, 20), true, me);
            world.build(new Vector2f(14, 5), new Vector2f(15, 7), me, (short) 9);
            world.placeTrap((short) 1, new Point(13, 5), me);
            world.placeDoor((short) 1, new Point(17, 14), me);
            world.castKeeperSpell((short) 2, null, new Point(14, 14), new Vector2f(14, 14), me);
            for (int i = 0; i < 3; i++) {
                world.getCreaturesController().spawnCreature((short) (3 + i), (short) 4, 2, new Vector2f(14, 13), ICreaturesController.SpawnType.PLACE);
            }
        });
        game.runPlayerAction(() -> world.sell(new Vector2f(5, 13), new Vector2f(5, 13), me));
    }

    /** All that can be seen of a dungeon, to compare two */
    static java.util.SortedMap<String, String> describe(com.simsilica.es.EntityData entities) throws ReflectiveOperationException {
        java.util.SortedMap<String, String> all = new java.util.TreeMap<>();
        for (Map.Entry<Class<?>, Object> handler : ((Map<Class<?>, Object>) get(entities, "handlers")).entrySet()) {
            for (Map.Entry<?, ?> component : ((Map<?, ?>) get(handler.getValue(), "components")).entrySet()) {
                StringBuilder text = new StringBuilder();
                for (Field field : handler.getKey().getDeclaredFields()) {
                    if (!Modifier.isStatic(field.getModifiers())) {
                        field.setAccessible(true);
                        Object value = field.get(component.getValue());
                        text.append(field.getName()).append('=').append(value instanceof Object[] array ? java.util.Arrays.deepToString(array) : value)
                                .append(' ');
                    }
                }
                all.put(handler.getKey().getSimpleName() + " " + component.getKey(), text.toString().replaceAll("@[0-9a-f]+", "@"));
            }
        }
        return all;
    }

    /** What is held in the hand is saved, too. */
    public static void pickUp(toniarts.openkeeper.game.state.loop.GameLoopManager game, com.simsilica.es.EntityData entities) {
        game.runPlayerAction(() -> {
            for (com.simsilica.es.EntityId id : entities.findEntities(null, toniarts.openkeeper.game.component.CreatureComponent.class,
                    toniarts.openkeeper.game.component.Owner.class)) {
                if (entities.getComponent(id, toniarts.openkeeper.game.component.Owner.class).ownerId == 3) {
                    game.getGameController().getGameWorldController().pickUp(id, (short) 3);
                    return;
                }
            }
        });
    }

    private static void map(IKwdFile level, Map<Short, Terrain> terrains) throws ReflectiveOperationException {
        Tile[][] tiles = new Tile[SIZE][SIZE];
        for (int x = 0; x < SIZE; x++) {
            for (int y = 0; y < SIZE; y++) {
                boolean edge = x == 0 || y == 0 || x == SIZE - 1 || y == SIZE - 1;
                tiles[x][y] = make(Tile.class);
                tile(tiles, x, y, edge ? ROCK : x % 9 == 4 ? GOLD : DIRT, 2);
            }
        }
        for (short keeper = 3; keeper < 5; keeper++) {
            int at = keeper == 3 ? 4 : 24;
            fill(tiles, at, at, 13, 13, CLAIMED, keeper);
            fill(tiles, at + 1, at + 1, 5, 5, ROOM_TERRAIN + 5, keeper);
            fill(tiles, at + 7, at + 1, 3, 3, ROOM_TERRAIN + 3, keeper);
            fill(tiles, at + 1, at + 7, 4, 3, ROOM_TERRAIN + 1, keeper);
            fill(tiles, at + 6, at + 7, 3, 3, ROOM_TERRAIN + 2, keeper);
            fill(tiles, at + 10, at + 6, 3, 3, ROOM_TERRAIN + 4, keeper);
            fill(tiles, at + 10, at + 10, 3, 3, ROOM_TERRAIN + 7, keeper);
            fill(tiles, at + 6, at + 10, 3, 3, ROOM_TERRAIN + 6, keeper);
        }
        fill(tiles, 17, 14, 14, 2, PATH, 2);
        fill(tiles, 29, 14, 2, 10, PATH, 2);
        GameMap map = new GameMap(SIZE, SIZE);
        set(map, "tiles", tiles);
        set(map, "water", terrains.get(WATER));
        set(map, "lava", terrains.get(LAVA));
        set(level, "map", map);
    }

    private static void fill(Tile[][] tiles, int left, int top, int w, int h, int terrain, int owner) throws ReflectiveOperationException {
        for (int x = left; x < left + w; x++) {
            for (int y = top; y < top + h; y++) {
                tile(tiles, x, y, terrain, owner);
            }
        }
    }

    private static void tile(Tile[][] tiles, int x, int y, int terrain, int owner) throws ReflectiveOperationException {
        set(tiles[x][y], "terrainId", (short) terrain);
        set(tiles[x][y], "playerId", (short) owner);
    }

    private static void things(IKwdFile level) throws ReflectiveOperationException {
        List<Thing.KeeperCreature> all = new ArrayList<>();
        for (short keeper = 3; keeper < 5; keeper++) {
            int at = keeper == 3 ? 4 : 24;
            for (int i = 0; i < 12; i++) {
                Thing.KeeperCreature creature = make(Thing.KeeperCreature.class);
                set(creature, "posX", at + 6);
                set(creature, "posY", at + i);
                set(creature, "creatureId", (short) (i < 5 ? 1 : 3 + i % 3));
                set(creature, "level", (short) (1 + i % 3));
                set(creature, "initialHealth", 100);
                set(creature, "playerId", keeper);
                all.add(creature);
            }
        }
        ((Map) get(level, "thingsByType")).put(Thing.KeeperCreature.class, all);
    }

    private static Creature creature(short id) throws ReflectiveOperationException {
        Creature creature = make(Creature.class);
        boolean worker = id < 3;
        set(creature, "name", "Creature " + id);
        set(creature, "creatureId", id);
        set(creature, "lairObjectId", (short) (100 + id));
        set(creature, "meleeDamage", 10);
        set(creature, "meleeRange", 1f);
        set(creature, "meleeRecharge", 1f);
        set(creature, "shotDelay", 0.2f);
        EnumSet<Creature.CreatureFlag> flags = EnumSet.of(Creature.CreatureFlag.CAN_BE_PICKED_UP, Creature.CreatureFlag.CAN_BE_SLAPPED);
        if (worker) {
            flags.add(Creature.CreatureFlag.IS_WORKER);
        }
        set(creature, "flags", flags);
        for (Creature.AnimationType type : Creature.AnimationType.values()) {
            ((Map) get(creature, "animation")).put(type, make(ArtResource.class));
        }
        set(creature, "fightStyle", Creature.FightStyle.BLOCKER);
        Object attributes = get(creature, "attributes");
        for (Field field : attributes.getClass().getDeclaredFields()) {
            if (!Modifier.isStatic(field.getModifiers()) && field.getType().isPrimitive() && field.getType() != boolean.class) {
                String name = field.getName().toLowerCase();
                double value = name.contains("hp") || name.contains("health") ? 200.0 : name.contains("speed") ? 1 : name.contains("exp") ? 50
                        : name.equals("width") || name.contains("height") ? 0.4 : name.contains("distance") ? 6 : 5;
                number(field, attributes, value);
            }
        }
        if (!worker) {
            Object jobs = Array.newInstance(Creature.JobPreference.class, 1);
            Creature.JobPreference job = make(Creature.JobPreference.class);
            set(job, "jobType", id == 3 ? Creature.JobType.RESEARCH : Creature.JobType.TRAIN);
            set(job, "chance", 100);
            Array.set(jobs, 0, job);
            set(creature, "happyJobs", jobs);
        }
        return creature;
    }

    private static void terrain(Map<Short, Terrain> all, short id, String name, Terrain.TerrainFlag... flags) throws ReflectiveOperationException {
        Terrain terrain = make(Terrain.class);
        set(terrain, "terrainId", id);
        set(terrain, "name", name);
        set(terrain, "startingHealth", 500);
        set(terrain, "maxHealth", 1000);
        set(terrain, "maxHealthTypeTerrainId", id);
        set(terrain, "destroyedTypeTerrainId", PATH);
        set(terrain, "manaGain", 1);
        EnumSet<Terrain.TerrainFlag> set = EnumSet.noneOf(Terrain.TerrainFlag.class);
        set.addAll(List.of(flags));
        set(terrain, "flags", set);
        all.put(id, terrain);
    }

    /** An object without nulls in it, as far as that goes. */
    static <T> T make(Class<T> type) throws ReflectiveOperationException {
        T made = null;
        for (Constructor<?> constructor : type.getDeclaredConstructors()) {
            if (constructor.getParameterCount() == 0) {
                constructor.setAccessible(true);
                made = (T) constructor.newInstance();
            }
        }
        if (made == null) {
            made = (T) Bare.create(type);
        }
        if (type == ArtResource.class) {
            Map<String, Number> data = new HashMap<>();
            data.put("frames", 10);
            data.put("fps", 10);
            set(made, "data", data);
        }
        for (Class<?> c = type; c != Object.class; c = c.getSuperclass()) {
            for (Field field : c.getDeclaredFields()) {
                field.setAccessible(true);
                if (!Modifier.isStatic(field.getModifiers()) && !field.getType().isPrimitive() && field.get(made) == null) {
                    Object value = empty(field);
                    if (value != null) {
                        field.set(made, value);
                    }
                }
            }
        }
        return made;
    }

    private static Object empty(Field field) throws ReflectiveOperationException {
        Class<?> type = field.getType();
        if (type == String.class) {
            return "";
        } else if (type == EnumSet.class) {
            return EnumSet.noneOf((Class) ((ParameterizedType) field.getGenericType()).getActualTypeArguments()[0]);
        } else if (type == List.class) {
            return new ArrayList<>();
        } else if (type == Map.class) {
            return new HashMap<>();
        } else if (type == Set.class) {
            return new HashSet<>();
        } else if (type == Object.class) {
            return new Object();
        } else if (type == Vector3f.class) {
            return new Vector3f();
        } else if (type.isArray()) {
            Object array = Array.newInstance(type.getComponentType(), type.getComponentType().isPrimitive() ? 4 : 0);
            return array;
        } else if (type.isEnum()) {
            for (Object constant : type.getEnumConstants()) {
                if (((Enum<?>) constant).name().equals("NONE")) {
                    return constant;
                }
            }
            return type.getEnumConstants()[0];
        }
        return null;
    }

    static Object get(Object object, String name) throws ReflectiveOperationException {
        return field(object, name).get(object);
    }

    static void set(Object object, String name, Object value) throws ReflectiveOperationException {
        Field field = field(object, name);
        if (value instanceof Number number && field.getType().isPrimitive()) {
            number(field, object, number.doubleValue());
        } else {
            field.set(object, value);
        }
    }

    private static void number(Field field, Object object, double value) throws ReflectiveOperationException {
        field.setAccessible(true);
        switch (field.getType().getName()) {
            case "int" -> field.setInt(object, (int) value);
            case "short" -> field.setShort(object, (short) value);
            case "byte" -> field.setByte(object, (byte) value);
            case "long" -> field.setLong(object, (long) value);
            case "float" -> field.setFloat(object, (float) value);
            case "double" -> field.setDouble(object, value);
            default -> throw new IllegalArgumentException(field.toString());
        }
    }

    private static Field field(Object object, String name) throws ReflectiveOperationException {
        for (Class<?> c = object.getClass(); c != null; c = c.getSuperclass()) {
            for (Field field : c.getDeclaredFields()) {
                if (field.getName().equals(name)) {
                    field.setAccessible(true);
                    return field;
                }
            }
        }
        throw new NoSuchFieldException(object.getClass() + "." + name);
    }

    /** Makes objects without running a constructor. */
    static final class Bare {

        static Object create(Class<?> type) throws ReflectiveOperationException {
            Class<?> unsafe = Class.forName("sun.misc.Unsafe");
            Field field = unsafe.getDeclaredField("theUnsafe");
            field.setAccessible(true);
            return unsafe.getMethod("allocateInstance", Class.class).invoke(field.get(null), type);
        }
    }
}
