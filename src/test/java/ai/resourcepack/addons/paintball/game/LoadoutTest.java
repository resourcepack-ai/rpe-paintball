package ai.resourcepack.addons.paintball.game;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Which item components a marker is given, without a server.
 *
 * <p>The strings are what {@code /give} would take, and the server is what
 * accepts or refuses them. Paper 26.3 refuses {@code minecraft:swing_animation}.
 * One string that also carries the trigger is refused as a whole, so the
 * marker cannot fire. The hands are chosen from what a server accepts, and
 * the trigger is always its own string.
 */
class LoadoutTest {

    private static final String ATTACK_ANIMATION = "minecraft:attack_animation={type:\"none\",duration:0}";
    private static final String SWING_ANIMATION = "minecraft:swing_animation={type:\"none\"}";
    private static final String REACH = "minecraft:attack_range={min_reach:0f,max_reach:0f,"
            + "min_creative_reach:0f,max_creative_reach:0f,hitbox_margin:0f}";
    private static final String TRIGGER = "minecraft:consumable={consume_seconds:3600f,animation:\"none\","
            + "sound:\"minecraft:intentionally_empty\",has_consume_particles:false},"
            + "minecraft:use_effects={can_sprint:true,speed_multiplier:1.0f,interact_vibrations:false}";

    /** Every hands string a server is offered, because none of them is taken. */
    private static List<String> offered() {
        List<String> seen = new ArrayList<>();
        Loadout.markerComponentPlan(true, hands -> {
            seen.add(hands);
            return false;
        });
        return seen;
    }

    @Test
    void handsAreOfferedNewestFirstThenTheReachAlone() {
        List<String> hands = offered();
        assertEquals(List.of(ATTACK_ANIMATION + "," + REACH, SWING_ANIMATION + "," + REACH, REACH), hands);
        for (String attempt : hands) {
            assertFalse(attempt.contains("consumable"), attempt);
            assertFalse(attempt.contains("use_effects"), attempt);
        }
    }

    @Test
    void paper263KeepsAttackAnimationAndTheTriggerApart() {
        // 26.3 rejects swing_animation and accepts attack_animation.
        List<String> plan = Loadout.markerComponentPlan(true, hands -> !hands.contains("minecraft:swing_animation"));
        assertEquals(List.of(ATTACK_ANIMATION + "," + REACH, TRIGGER), plan);
    }

    @Test
    void olderServersKeepSwingAnimationAndTheTriggerApart() {
        // 1.21.11 through 26.2 reject attack_animation and accept swing_animation.
        List<String> plan = Loadout.markerComponentPlan(true, hands -> !hands.contains("minecraft:attack_animation"));
        assertEquals(List.of(SWING_ANIMATION + "," + REACH, TRIGGER), plan);
    }

    @Test
    void neitherAnimationFallsBackToReachAndStillFires() {
        List<String> plan = Loadout.markerComponentPlan(true, hands -> !hands.contains("_animation"));
        assertEquals(List.of(REACH, TRIGGER), plan);
    }

    @Test
    void aRefusedAnimationDoesNotTakeTheTriggerWithIt() {
        List<String> plan = Loadout.markerComponentPlan(true, hands -> false);
        assertEquals(List.of(TRIGGER), plan);
    }

    @Test
    void aMarkerThatDoesNotFireHasNoTrigger() {
        List<String> plan = Loadout.markerComponentPlan(false, hands -> true);
        assertEquals(List.of(ATTACK_ANIMATION + "," + REACH), plan);
    }

    @Test
    void warningsSayTheMarkerFiresOnlyWhenItDoes() {
        String swing = Loadout.swingWarning("unknown", true);
        assertTrue(swing.contains("It still fires"), swing);
        assertTrue(swing.contains("swings instead of aiming"), swing);
        assertFalse(swing.contains("will not fire"), swing);

        String swingLost = Loadout.swingWarning("unknown", false);
        assertFalse(swingLost.contains("still fires"), swingLost);
        assertTrue(swingLost.contains("swings instead of aiming"), swingLost);

        String hands = Loadout.handsWarning("unknown", true);
        assertTrue(hands.contains("It still fires"), hands);
        assertTrue(hands.contains("can hit somebody"), hands);
        assertFalse(hands.contains("will not fire"), hands);

        String handsLost = Loadout.handsWarning("unknown", false);
        assertFalse(handsLost.contains("still fires"), handsLost);
        assertTrue(handsLost.contains("can hit somebody"), handsLost);

        String trigger = Loadout.triggerWarning("unknown");
        assertTrue(trigger.contains("will not fire"), trigger);
        assertFalse(trigger.contains("still fires"), trigger);
        assertFalse(trigger.contains("swings instead of aiming"), trigger);
    }
}
