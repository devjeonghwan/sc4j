package org.fogofwarlabs.sc4j.engine.mod.room;

import org.fogofwarlabs.sc4j.engine.game.ControllerKind;
import org.fogofwarlabs.sc4j.engine.game.GameSetup;
import org.fogofwarlabs.sc4j.engine.game.PlayerSlot;
import org.fogofwarlabs.sc4j.engine.game.Team;
import org.fogofwarlabs.sc4j.engine.lockstep.LockstepPeer;
import org.fogofwarlabs.sc4j.engine.net.lobby.RoomMember;
import org.fogofwarlabs.sc4j.engine.net.lobby.RoomSlot;
import org.fogofwarlabs.sc4j.engine.net.lobby.RoomState;
import org.fogofwarlabs.sc4j.engine.net.lobby.SlotState;
import org.fogofwarlabs.sc4j.engine.net.room.NetworkGameSettings;
import org.fogofwarlabs.sc4j.engine.net.room.RoomModData;
import org.fogofwarlabs.sc4j.net.discovery.RoomDescription;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.List;

/**
 * Tests the room rules of a mod's games: a new room has an open slot of every playing slot of the mod's setup of the map and, without a given
 * capacity, takes one member per slot; the setup at the start keeps the map's neutral players and the mod's factions of slots without a choice
 * and gives the members' slots the member kind, the published mod data comes from the hook, and the games' default room rules publish the
 * room's turn rate.
 */
final class ModRoomRulesTest {
    private static final long SEED = 20261217L;

    private static @NotNull RoomSlot requireSlot(@NotNull RoomState room, int index) {
        RoomSlot slot = room.findSlot(index);

        Assertions.assertNotNull(slot, "the room has the slot");

        return slot;
    }


    @Test
    void a_new_room_has_an_open_slot_of_every_playing_slot_of_the_mod_setup() throws IOException {
        RoomGameScenario scenario = new RoomGameScenario();
        RoomState room = scenario.createRoom();
        List<RoomSlot> slots = room.getSlots();

        Assertions.assertEquals(RoomGameScenario.PLAYER_COUNT, slots.size(), "the neutral slot is no room slot");

        for (RoomSlot slot : slots) {
            Assertions.assertEquals(SlotState.OPEN, slot.getState());
            Assertions.assertEquals(Team.NONE, slot.getTeam());
            Assertions.assertEquals(slot.getIndex(), slot.getColorIndex());
            Assertions.assertNull(slot.getFaction());
        }

        Assertions.assertEquals(List.of(RoomGameScenario.FIRST_SLOT, RoomGameScenario.SECOND_SLOT), slots.stream().map(RoomSlot::getIndex).toList());
    }

    @Test
    void create_room_should_take_one_member_per_room_slot_without_a_capacity() throws IOException {
        RoomGameScenario scenario = new RoomGameScenario();
        NetworkGameSettings settings = scenario.getSettings();
        RoomState room = scenario.getRoomRules().createRoom(scenario.getMap(), settings.createTurnBasedRules(settings.getDefaultTurnRate()));

        Assertions.assertEquals(RoomGameScenario.PLAYER_COUNT, room.getSlots().size());
        Assertions.assertEquals(RoomGameScenario.PLAYER_COUNT, room.getCapacity());
        Assertions.assertEquals(scenario.createRoom(), room, "the same room as with a capacity of its slots");
    }

    @Test
    void the_setup_keeps_the_neutral_players_and_the_mod_factions_and_gives_members_the_member_kind() throws IOException {
        RoomGameScenario scenario = new RoomGameScenario();
        ModRoomRules rules = scenario.getRoomRules();
        RoomState room = scenario.createRoom().withJoined(new RoomMember(new LockstepPeer(0), "first"));
        RoomSlot second = requireSlot(room, RoomGameScenario.SECOND_SLOT);

        room = room.withSlot(second.withState(SlotState.COMPUTER).withFaction(scenario.getScenario().getWardens()));

        GameSetup people = rules.createSetup(room, SEED);

        rules.setMemberKind(ControllerKind.COMPUTER);

        GameSetup computers = rules.createSetup(room, SEED);
        GameSetup mod = scenario.createSetup(scenario.getMap(), SEED);

        Assertions.assertEquals(mod.getPlayers().stream().map(PlayerSlot::getSlotIndex).toList(),
                                people.getPlayers().stream().map(PlayerSlot::getSlotIndex).toList(), "the map's neutral slot stays");
        Assertions.assertEquals(mod.getPlayerCount(), people.getPlayerCount());
        Assertions.assertEquals(SEED, people.getSeed());
        Assertions.assertEquals(ControllerKind.HUMAN, people.getPlayers().get(0).getControllerKind());
        Assertions.assertEquals(ControllerKind.COMPUTER, computers.getPlayers().get(0).getControllerKind());
        Assertions.assertSame(scenario.getScenario().getWardens(), people.getPlayers().get(0).getFaction(), "the mod's faction of the slot");
        Assertions.assertEquals(ControllerKind.COMPUTER, people.getPlayers().get(1).getControllerKind());
        Assertions.assertSame(scenario.getScenario().getWardens(), people.getPlayers().get(1).getFaction(), "the slot's own faction");
        Assertions.assertEquals(ControllerKind.NEUTRAL, people.getPlayers().get(2).getControllerKind());
    }

    @Test
    void the_published_mod_data_comes_from_the_hook() throws IOException {
        RoomGameScenario scenario = new RoomGameScenario();
        ModRoomRules rules = scenario.getRoomRules();
        NetworkGameSettings settings = scenario.getSettings();
        RoomState room = scenario.createRoom();

        Assertions.assertSame(RoomModData.NONE, rules.getModData());
        Assertions.assertEquals(0, rules.describe(room).length, "no mod data by default");

        rules.setModData(settings.createTurnRateData());

        Assertions.assertArrayEquals(new byte[]{(byte) settings.getDefaultTurnRate()}, rules.describe(room));
    }

    @Test
    void create_room_rules_should_publish_the_room_turn_rate_by_default() throws IOException {
        RoomGameScenario scenario = new RoomGameScenario();
        NetworkGameSettings settings = scenario.getSettings();
        ModRoomRules rules = scenario.createRoomRules(settings);
        int turnRate = settings.getTurnRates().getFirst();
        RoomState room = rules.createRoom(scenario.getMaps().getFirst(), RoomGameScenario.PLAYER_COUNT, settings.createTurnBasedRules(turnRate));
        RoomDescription description = new RoomDescription("room", room.getMap().getName(), 1, RoomGameScenario.PLAYER_COUNT, rules.describe(room));

        Assertions.assertSame(scenario, rules.getGames());
        Assertions.assertEquals(ControllerKind.HUMAN, rules.getMemberKind());
        Assertions.assertEquals(turnRate, settings.readTurnRate(description), "the published turn rate");
    }
}
