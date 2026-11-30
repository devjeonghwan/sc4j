package org.fogofwarlabs.sc4j.demo;

import org.fogofwarlabs.sc4j.base.log.Logger;
import org.fogofwarlabs.sc4j.demo.content.DemoContent;
import org.fogofwarlabs.sc4j.demo.game.DemoGames;
import org.fogofwarlabs.sc4j.demo.map.DemoMaps;
import org.fogofwarlabs.sc4j.demo.net.DemoLobby;
import org.fogofwarlabs.sc4j.demo.net.DemoNetworkGame;
import org.fogofwarlabs.sc4j.demo.net.DemoNetworkSettings;
import org.fogofwarlabs.sc4j.engine.command.CommandSink;
import org.fogofwarlabs.sc4j.engine.game.*;
import org.fogofwarlabs.sc4j.engine.mod.*;
import org.fogofwarlabs.sc4j.engine.net.NetworkClock;
import org.fogofwarlabs.sc4j.engine.net.beaconlink.*;
import org.fogofwarlabs.sc4j.engine.net.lobby.*;
import org.fogofwarlabs.sc4j.engine.order.IssueOrderCommand;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.replay.*;
import org.fogofwarlabs.sc4j.engine.rollback.RollbackSession;
import org.fogofwarlabs.sc4j.engine.rollback.RollbackSettings;
import org.fogofwarlabs.sc4j.engine.simulation.Simulation;
import org.fogofwarlabs.sc4j.install.ModFiles;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.LockSupport;

/**
 * Runs the demo headless for the runtime ({@code --headless}), without window, audio and input:
 * <ul>
 *     <li>without {@code --replay}, {@code --join} and {@value #HOST_ARGUMENT}, it plays a game of two computer players to its end and writes
 *     the replay to {@value #REPLAY_PATH} in the mod storage;</li>
 *     <li>with {@value #HOST_ARGUMENT} or the runtime's {@code --join}, it plays a network game of two machines on the loopback address: the
 *     host opens a room on any free port and writes its lobby port to the given file, the joiner joins the room at the address
 *     {@code --join} names; each machine's slot is a computer player every machine runs, and the person at each machine sends its first worker
 *     to scout the other start location at tick {@value #NETWORK_ORDER_TICK}, a command that travels with the turns and runs on both
 *     machines at the same tick. Each machine writes the replay to
 *     {@value #NETWORK_REPLAY_PATH};</li>
 *     <li>with {@value #BEACON_LINK_HOST_ARGUMENT} or {@value #BEACON_LINK_JOIN_ARGUMENT}, it plays the same network game over Beacon.Link:
 *     both machines open a Beacon.Link session with the nodes of the runtime's command line ({@code --seed host:port}; a node on the loopback
 *     address keeps every socket on it), the host publishes a room, the joiner searches the rooms of the demo until it finds one and joins it;
 *     the lobby and the game go over the overlay's channels;</li>
 *     <li>with {@code --replay}, it plays a replay of the engine format back and fails when the replayed game misses a state hash checkpoint
 *     of the recording.</li>
 * </ul>
 * The demo's own arguments (after {@code --}): {@code --map <name>} (default {@value DemoMaps#ASHEN_FORD}), {@code --seed <number>},
 * {@value #HOST_ARGUMENT} {@code <file>}, {@code --tick-hashes <file>}, which writes the state hash after every tick as one
 * hexadecimal number per line, so that two runs can be compared, and {@value #OUTCOME_ARGUMENT} {@code <file>}, which writes the ticks
 * and every player's outcome. For trying the tick-stamped session: {@value #ROLLBACK_ARGUMENT} makes a host start a tick-stamped game that
 * allows rollback ({@link RollbackSettings#DEFAULTS}), which every machine plays for {@value #ROLLBACK_TICK_COUNT} ticks (the per-tick
 * hashes are those of the confirmed ticks), and {@value #JITTER_ARGUMENT} {@code <milliseconds>} adds that much jitter, half of it as
 * latency, and {@value #JITTER_LOSS_PERCENT}% loss to the game link of a network game on the loopback address.
 */
public final class DemoHeadlessRunner implements HeadlessRunner {
    /**
     * The storage path of the replay of the last played game.
     */
    public static final @NotNull String REPLAY_PATH = "replays/last-game." + EngineReplayFormat.FILE_EXTENSION;
    /**
     * The storage path of the replay of the last played network game.
     */
    public static final @NotNull String NETWORK_REPLAY_PATH = "replays/last-network-game." + EngineReplayFormat.FILE_EXTENSION;
    /**
     * The argument that names the map.
     */
    public static final @NotNull String MAP_ARGUMENT = "--map";
    /**
     * The argument that gives the seed.
     */
    public static final @NotNull String SEED_ARGUMENT = "--seed";
    /**
     * The argument that names the file of the per-tick state hashes.
     */
    public static final @NotNull String TICK_HASHES_ARGUMENT = "--tick-hashes";
    /**
     * The argument that names the file of the game's outcome.
     */
    public static final @NotNull String OUTCOME_ARGUMENT = "--outcome";
    /**
     * The argument that hosts a network game and names the file the lobby port is written to.
     */
    public static final @NotNull String HOST_ARGUMENT = "--host";
    /**
     * The argument that hosts a network game over Beacon.Link at the nodes of the runtime's command line.
     */
    public static final @NotNull String BEACON_LINK_HOST_ARGUMENT = "--beaconlink-host";
    /**
     * The argument that joins a network game over Beacon.Link that the nodes of the runtime's command line list.
     */
    public static final @NotNull String BEACON_LINK_JOIN_ARGUMENT = "--beaconlink-join";
    /**
     * The argument that makes a host start a tick-stamped game that allows rollback.
     */
    public static final @NotNull String ROLLBACK_ARGUMENT = "--rollback";
    /**
     * The argument that adds jitter, latency and loss to the game link of a network game on the loopback address.
     */
    public static final @NotNull String JITTER_ARGUMENT = "--jitter";
    /**
     * The share of game datagrams the link of {@value #JITTER_ARGUMENT} loses, in percent.
     */
    public static final int JITTER_LOSS_PERCENT = 5;
    /**
     * The ticks every machine of a tick-stamped network game plays.
     */
    public static final int ROLLBACK_TICK_COUNT = 2000;
    /**
     * The seed of a game without {@value #SEED_ARGUMENT}.
     */
    public static final long DEFAULT_SEED = 1L;
    /**
     * The ticks after which a game without outcome ends.
     */
    public static final int TICK_LIMIT = 100000;
    /**
     * The ticks between two state hash checkpoints of a recorded replay.
     */
    public static final int CHECKPOINT_INTERVAL = 100;
    /**
     * The tick at which the person at each machine of a network game sends a worker to scout.
     */
    public static final int NETWORK_ORDER_TICK = 240;
    /**
     * The time a network game waits for its room, its turns or its departure before it fails.
     */
    public static final long NETWORK_TIMEOUT_MILLIS = 60000L;

    private static final @NotNull String HOST_NAME = "host";
    private static final @NotNull String JOINER_NAME = "joiner";
    private static final @NotNull String PORT_FILE_SUFFIX = ".part";
    private static final long WAIT_NANOS = TimeUnit.MICROSECONDS.toNanos(200L);
    private static final long SEARCH_PAUSE_NANOS = TimeUnit.MILLISECONDS.toNanos(200L);
    private static final long JITTER_LATENCY_DIVISOR = 2L;

    private static long parseSeed(@Nullable String seedText) throws ModException {
        if (seedText == null) {
            return DEFAULT_SEED;
        }

        try {
            return Long.parseLong(seedText);
        } catch (NumberFormatException exception) {
            throw ModException.create(exception, "The seed {0} is not a number.", seedText);
        }
    }

    private static long parseMillis(@NotNull String text) throws ModException {
        long millis;

        try {
            millis = Long.parseLong(text.trim());
        } catch (NumberFormatException exception) {
            throw ModException.create(exception, "The demo argument {0} needs a time in milliseconds, not {1}.", JITTER_ARGUMENT, text);
        }

        if (millis < 0L) {
            throw ModException.create("The demo argument {0} needs a time of 0 or more milliseconds, not {1}.", JITTER_ARGUMENT, text);
        }

        return millis;
    }

    private static void writeTickHashes(@NotNull Path file, @NotNull List<@NotNull Long> tickHashes) throws IOException {
        StringBuilder text = new StringBuilder();

        for (long hash : tickHashes) {
            text.append(Long.toHexString(hash)).append('\n');
        }

        Files.writeString(file, text, StandardCharsets.UTF_8);
    }

    private static @NotNull String describeOutcome(@NotNull Game game) {
        StringBuilder outcomes = new StringBuilder();

        for (int index = 0; index < game.getPlayerCount(); index++) {
            outcomes.append(' ').append(index).append('=').append(DemoGames.getOutcome(game, game.getPlayer(index)));
        }

        return outcomes.toString();
    }

    private static void waitBriefly() {
        LockSupport.parkNanos(WAIT_NANOS);
    }


    private final @NotNull DemoContent content;
    private final @NotNull DemoMaps maps;
    private final @NotNull ModFiles files;
    private final @NotNull List<@NotNull String> arguments;
    private final @NotNull Logger logger;

    /**
     * Creates a {@link DemoHeadlessRunner} instance.
     *
     * @param content   the demo's content
     * @param maps      the demo's maps
     * @param files     the mod's files
     * @param arguments the demo's own command line arguments, copied
     * @param logger    the logger of the mod
     */
    public DemoHeadlessRunner(@NotNull DemoContent content, @NotNull DemoMaps maps, @NotNull ModFiles files,
                              @NotNull List<@NotNull String> arguments, @NotNull Logger logger) {
        this.content   = content;
        this.maps      = maps;
        this.files     = files;
        this.arguments = List.copyOf(arguments);
        this.logger    = logger;
    }

    /**
     * Runs the mod headless until the launch request is done.
     * <p>
     * Plays a computer game, a network game or the requested replay.
     *
     * @param run     the mod's run: context, identity, game definition, resources, formats and services
     * @param request what to start: a replay to play or a game to join
     * @throws ModException if the mod refuses the launch request or its run fails
     */
    @Override
    public void run(@NotNull ModRun run, @NotNull LaunchRequest request) throws ModException {
        DemoGames games = new DemoGames(run.getGameDefinition(), this.content, this.maps);
        ReplayRequest replayRequest = request.getReplay();
        Path replay = replayRequest == null ? null : replayRequest.getFile();
        ReplayFormat replayFormat = replayRequest == null ? run.getReplayFormats().getFirst() : replayRequest.getFormat();

        if (!(replayFormat instanceof EngineReplayFormat format)) {
            throw ModException.create("The demo plays only replays of the engine format, not {0}.", replayFormat);
        }

        String mapName = this.findArgument(MAP_ARGUMENT);
        String seedText = this.findArgument(SEED_ARGUMENT);
        String hashesFile = this.findArgument(TICK_HASHES_ARGUMENT);
        String outcomeFile = this.findArgument(OUTCOME_ARGUMENT);
        String hostFile = this.findArgument(HOST_ARGUMENT);
        boolean linkHost = this.arguments.contains(BEACON_LINK_HOST_ARGUMENT);
        boolean linkJoin = this.arguments.contains(BEACON_LINK_JOIN_ARGUMENT);
        List<Long> tickHashes = new ArrayList<>();
        Game game;

        try {
            if (replay != null) {
                game = this.playReplay(games, format, replay, tickHashes);
            } else if (linkHost || linkJoin) {
                game = this.playLinkGame(games, format, run, this.requireMap(mapName), parseSeed(seedText), linkHost, tickHashes);
            } else if (hostFile != null || request.getJoin() != null) {
                game = this.playNetworkGame(games, format, run, request.getJoin(), this.requireMap(mapName), parseSeed(seedText), hostFile,
                                            tickHashes);
            } else {
                game = this.playComputerGame(games, format, this.requireMap(mapName), parseSeed(seedText), tickHashes);
            }

            if (hashesFile != null) {
                writeTickHashes(Path.of(hashesFile), tickHashes);
            }

            if (outcomeFile != null) {
                Files.writeString(Path.of(outcomeFile), "ticks " + game.getClock().getTick() + '\n' + describeOutcome(game).trim() + '\n',
                                  StandardCharsets.UTF_8);
            }
        } catch (IOException exception) {
            throw ModException.create(exception, "The demo game failed: {0}", exception.getMessage());
        }
    }

    private @NotNull MapReference requireMap(@Nullable String mapName) throws ModException {
        String name = mapName != null ? mapName : DemoMaps.ASHEN_FORD;

        try {
            return this.maps.requireReference(name);
        } catch (IllegalArgumentException exception) {
            throw ModException.create(exception, "Unknown map {0}.", name);
        }
    }

    private @NotNull Game playComputerGame(@NotNull DemoGames games, @NotNull EngineReplayFormat format, @NotNull MapReference map, long seed,
                                           @NotNull List<@NotNull Long> tickHashes) throws IOException {
        GameSetup setup = games.createComputerSetup(map, seed);
        Game game = games.createGame(setup);
        ReplayRecorder recorder = format.createRecorder(setup, CHECKPOINT_INTERVAL);
        Simulation simulation = new Simulation(game);

        simulation.setRecorder(recorder);

        while (!DemoGames.isOver(game) && simulation.getTick() < TICK_LIMIT) {
            simulation.tick();
            tickHashes.add(simulation.computeTickHash());
        }

        this.writeReplay(REPLAY_PATH, format.write(recorder.createReplay()));
        this.logOutcome(game, "game on " + map.getName() + " with seed " + seed);

        return game;
    }

    /**
     * Plays a network game of two machines on the loopback address: hosts or joins the room, waits until both members have the map and are
     * ready, plays the started game to its end, leaves it and writes the replay.
     */
    private @NotNull Game playNetworkGame(@NotNull DemoGames games, @NotNull EngineReplayFormat format,
                                          @NotNull ModRun run, @Nullable JoinTarget join,
                                          @NotNull MapReference map, long seed, @Nullable String hostFile,
                                          @NotNull List<@NotNull Long> tickHashes) throws ModException, IOException {
        String jitterText = this.findArgument(JITTER_ARGUMENT);
        DemoNetworkSettings settings = DemoNetworkSettings.ANY_PORTS;
        GameSetupCodec codec = this.content.createSetupCodec();
        InetSocketAddress address = join == null ? null : join.findAddress();

        if (jitterText != null) {
            long jitterMillis = parseMillis(jitterText);

            settings = settings.withLink(jitterMillis / JITTER_LATENCY_DIVISOR, jitterMillis, JITTER_LOSS_PERCENT);
        }

        long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(NETWORK_TIMEOUT_MILLIS);
        DemoLobby lobby;

        if (hostFile == null && address == null) {
            throw ModException.create("The demo joins a network game at an address, not {0}.", join);
        }

        try {
            lobby = hostFile != null ? DemoLobby.host(settings, run.getIdentity(), codec, this.maps, HOST_NAME, DemoLobby.createRoomName(HOST_NAME),
                                                      map, NetworkClock.SYSTEM)
                                     : DemoLobby.join(settings, run.getIdentity(), codec, this.maps, JOINER_NAME, address);
        } catch (IllegalArgumentException exception) {
            throw ModException.create(exception, "The demo cannot join {0}.", join);
        }

        NetworkGameStart start;

        try {
            if (hostFile != null) {
                Path portFile = Path.of(hostFile);
                Path partFile = Path.of(hostFile + PORT_FILE_SUFFIX);

                Files.writeString(partFile, Integer.toString(lobby.getLobby().getLocalAddress().getPort()), StandardCharsets.UTF_8);
                Files.move(partFile, portFile, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            }

            start = this.waitForStart(lobby, games, seed, deadline);
        } catch (IOException | ModException | RuntimeException exception) {
            lobby.close();

            throw exception;
        }

        return this.playStartedGame(games, format, map, lobby, start, settings, tickHashes);
    }

    /**
     * Plays a network game of two machines over Beacon.Link with the nodes of the runtime's command line: opens the session, hosts a room or
     * searches and joins the first room of the demo, waits until both members have the map, are ready and connected, plays the started game
     * to its end, leaves it and writes the replay.
     */
    private @NotNull Game playLinkGame(@NotNull DemoGames games, @NotNull EngineReplayFormat format, @NotNull ModRun run,
                                       @NotNull MapReference map, long seed, boolean host,
                                       @NotNull List<@NotNull Long> tickHashes) throws ModException, IOException {
        BeaconLink beaconLink = run.getServices().findBeaconLink();
        DemoNetworkSettings settings = DemoNetworkSettings.ANY_PORTS;
        GameSetupCodec codec = this.content.createSetupCodec();
        long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(NETWORK_TIMEOUT_MILLIS);

        if (beaconLink == null) {
            throw ModException.create("Beacon.Link is not available in this run: start it with a node (--seed host:port).");
        }

        BeaconLinkSession session;

        try {
            session = beaconLink.open();
        } catch (IllegalArgumentException exception) {
            throw ModException.create(exception, "The demo cannot open a Beacon.Link session: {0}", exception.getMessage());
        }

        DemoLobby lobby;
        NetworkGameStart start;

        try {
            this.waitForRegistration(session, deadline);
            lobby = host ? DemoLobby.host(session, run.getIdentity(), codec, this.maps, HOST_NAME, DemoLobby.createRoomName(HOST_NAME), map,
                                          DemoNetworkSettings.ROOM_CAPACITY, DemoNetworkSettings.DEFAULT_TURN_RATE, "", NetworkClock.SYSTEM)
                         : DemoLobby.join(session, this.findRoom(session, deadline), run.getIdentity(), codec, this.maps, JOINER_NAME, "",
                                          NetworkClock.SYSTEM);
        } catch (IOException | ModException | RuntimeException exception) {
            session.close();

            throw exception;
        }

        try {
            start = this.waitForStart(lobby, games, seed, deadline);
        } catch (IOException | ModException | RuntimeException exception) {
            lobby.close();

            throw exception;
        }

        return this.playStartedGame(games, format, map, lobby, start, settings, tickHashes);
    }

    private void waitForRegistration(@NotNull BeaconLinkSession session, long deadline) throws ModException, IOException {
        while (session.getObservedAddress() == null) {
            session.poll();

            LinkFailure failure = session.getFailure();

            if (failure != null) {
                throw ModException.create("Beacon.Link is not available: {0}", failure.getDescription());
            }

            if (System.nanoTime() > deadline) {
                throw ModException.create("No Beacon.Link node answered in {0} ms.", NETWORK_TIMEOUT_MILLIS);
            }

            waitBriefly();
        }
    }

    /**
     * Searches the rooms of the demo until a search finds one.
     */
    private @NotNull FoundRoom findRoom(@NotNull BeaconLinkSession session, long deadline) throws ModException, IOException {
        while (true) {
            RoomSearch search = session.searchRooms();

            while (!search.isComplete()) {
                session.poll();
                waitBriefly();
            }

            if (!search.getRooms().isEmpty()) {
                return search.getRooms().getFirst();
            }

            if (System.nanoTime() > deadline) {
                throw ModException.create("No Beacon.Link room of the demo was found in {0} ms.", NETWORK_TIMEOUT_MILLIS);
            }

            LockSupport.parkNanos(SEARCH_PAUSE_NANOS);
        }
    }

    private @NotNull Game playStartedGame(@NotNull DemoGames games, @NotNull EngineReplayFormat format, @NotNull MapReference map,
                                          @NotNull DemoLobby lobby, @NotNull NetworkGameStart start, @NotNull DemoNetworkSettings settings,
                                          @NotNull List<@NotNull Long> tickHashes) throws ModException, IOException {
        try (DemoNetworkGame network = new DemoNetworkGame(start, lobby, NetworkClock.SYSTEM, settings, this.content, games, format,
                                                           CHECKPOINT_INTERVAL)) {
            this.playNetworkTicks(network, games, tickHashes);
            network.finishDeparture();
            this.writeReplay(NETWORK_REPLAY_PATH, format.write(network.getRecorder().createReplay()));
            this.logOutcome(network.getGame(), "network game on " + map.getName() + " with seed " + start.getSetup().getSeed());

            return network.getGame();
        }
    }

    private @NotNull NetworkGameStart waitForStart(@NotNull DemoLobby room, @NotNull DemoGames games, long seed, long deadline) throws ModException, IOException {
        NetworkLobby lobby = room.getLobby();
        boolean readySent = false;

        while (true) {
            room.poll();

            NetworkGameStart start = lobby.getStart();
            LobbyMember local = lobby.getLocalMember();

            if (start != null) {
                return start;
            }

            if (lobby.getLobbyState() == LobbyState.REFUSED || lobby.getLobbyState() == LobbyState.CLOSED) {
                throw ModException.create("The network room ended before the start: {0} {1}", lobby.getLobbyState(), lobby.getRefusalText());
            }

            if (!readySent && local != null && local.getMapState() == LobbyMapState.PRESENT &&
                (lobby.isHost() || lobby.getMembers().size() == DemoNetworkSettings.ROOM_CAPACITY)) {
                lobby.setReady(true);
                readySent = true;
            }

            if (lobby.isHost() && lobby.getMembers().size() == DemoNetworkSettings.ROOM_CAPACITY && lobby.isReadyToStart()) {
                room.setRollbackSettings(this.arguments.contains(ROLLBACK_ARGUMENT) ? RollbackSettings.DEFAULTS : null);

                return room.start(games, ControllerKind.COMPUTER, seed);
            }

            if (System.nanoTime() > deadline) {
                throw ModException.create("The network room did not start in {0} ms.", NETWORK_TIMEOUT_MILLIS);
            }

            waitBriefly();
        }
    }

    private void playNetworkTicks(@NotNull DemoNetworkGame network, @NotNull DemoGames games, @NotNull List<@NotNull Long> tickHashes) throws ModException {
        if (network.getNetworkSession() instanceof RollbackSession rollback) {
            this.playRollbackTicks(network, rollback, games, tickHashes);

            return;
        }

        Game game = network.getGame();
        long waitStart = System.nanoTime();
        boolean ordered = false;

        while (!network.isOver() && game.getClock().getTick() < TICK_LIMIT) {
            if (!ordered && game.getClock().getTick() == NETWORK_ORDER_TICK) {
                this.sendScout(network, games);
                ordered = true;
            }

            if (network.runTick()) {
                tickHashes.add(game.computeStateHash());
                waitStart = System.nanoTime();
            } else if (System.nanoTime() - waitStart > TimeUnit.MILLISECONDS.toNanos(NETWORK_TIMEOUT_MILLIS)) {
                throw ModException.create("The network game waited too long for a turn at tick {0}.", game.getClock().getTick());
            } else {
                waitBriefly();
            }
        }
    }

    /**
     * Plays {@value #ROLLBACK_TICK_COUNT} ticks of a tick-stamped network game and waits until all of them are confirmed: the hashes are
     * those after each tick's latest run, which is its confirmed run once every tick is confirmed. The person's order goes out with the input of
     * the first tick stamped at or after {@value #NETWORK_ORDER_TICK}.
     */
    private void playRollbackTicks(@NotNull DemoNetworkGame network, @NotNull RollbackSession rollback, @NotNull DemoGames games,
                                   @NotNull List<@NotNull Long> tickHashes) throws ModException {
        long waitStart = System.nanoTime();
        boolean ordered = false;

        network.getSession().getSimulation().addTickListener((game, tick) -> {
            long hash = game.computeStateHash();

            if (tick < tickHashes.size()) {
                tickHashes.set(tick, hash);
            } else {
                tickHashes.add(hash);
            }
        });

        while (rollback.getTick() < ROLLBACK_TICK_COUNT) {
            if (!ordered && rollback.getStampTick() >= NETWORK_ORDER_TICK) {
                this.sendScout(network, games);
                ordered = true;
            }

            if (network.runTick()) {
                waitStart = System.nanoTime();
            } else {
                waitStart = this.waitForNetwork(waitStart, rollback.getTick());
            }
        }

        while (!network.update()) {
            waitStart = this.waitForNetwork(waitStart, rollback.getTick());
        }

        this.logger.info("DEMO: tick-stamped game: {0} rollbacks, {1} ticks run again, {2} mispredictions, {3} held ticks, last choice {4}.",
                         rollback.getRollbackCount(), rollback.getResimulatedTicks(), rollback.getMispredictionCount(), rollback.getTimeSyncHolds(),
                         rollback.getChoice());
    }

    private long waitForNetwork(long waitStart, int tick) throws ModException {
        if (System.nanoTime() - waitStart > TimeUnit.MILLISECONDS.toNanos(NETWORK_TIMEOUT_MILLIS)) {
            throw ModException.create("The network game waited too long for an input at tick {0}.", tick);
        }

        waitBriefly();

        return waitStart;
    }

    /**
     * Submits the person's order to send its first worker to the other start location, a command of the next turn.
     */
    private void sendScout(@NotNull DemoNetworkGame network, @NotNull DemoGames games) {
        Player player = network.getLocalPlayer();
        CommandSink sink = network.getSession().getCommandSink();
        IssueOrderCommand command = player == null ? null : games.createScoutOrder(network.getGame(), player);

        if (player != null && sink != null && command != null) {
            sink.submit(player, this.content.getOrders().getOrderCommand(), command);
        }
    }

    private @NotNull Game playReplay(@NotNull DemoGames games, @NotNull EngineReplayFormat format, @NotNull Path file,
                                     @NotNull List<@NotNull Long> tickHashes) throws ModException, IOException {
        EngineReplay replay = format.read(Files.readAllBytes(file));
        Game game;

        try {
            game = games.createGame(replay.getSetup());
        } catch (IllegalArgumentException exception) {
            throw ModException.create(exception, "The replay {0} is of a map the demo does not have: {1}", file, replay.getSetup().getMap().getName());
        }

        ReplayController controller = replay.createController(null);
        Simulation simulation = new Simulation(game, controller);

        while (!controller.isFinished()) {
            simulation.tick();
            tickHashes.add(simulation.computeTickHash());
        }

        if (controller.getMismatchCount() > 0) {
            throw ModException.create("The replay {0} does not reproduce its game: {1} state hash checkpoints differ.", file,
                                      controller.getMismatchCount());
        }

        this.logOutcome(game, "replay " + file);

        return game;
    }

    private void writeReplay(@NotNull String storagePath, byte @NotNull [] contents) throws IOException {
        Path replay = this.files.resolve(storagePath);

        Files.createDirectories(replay.getParent());
        Files.write(replay, contents);
    }

    private void logOutcome(@NotNull Game game, @NotNull String description) {
        this.logger.info("DEMO: {0} ended after {1} ticks:{2}", description, game.getClock().getTick(), describeOutcome(game));
    }

    private @Nullable String findArgument(@NotNull String name) throws ModException {
        int index = this.arguments.indexOf(name);

        if (index < 0) {
            return null;
        }

        if (index + 1 >= this.arguments.size()) {
            throw ModException.create("The demo argument {0} needs a value.", name);
        }

        return this.arguments.get(index + 1);
    }
}
