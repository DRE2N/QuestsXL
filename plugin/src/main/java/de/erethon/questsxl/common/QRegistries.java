package de.erethon.questsxl.common;

import de.erethon.questsxl.QuestsXL;
import de.erethon.questsxl.component.action.AddEventParticipationAction;
import de.erethon.questsxl.component.action.DelayAction;
import de.erethon.questsxl.component.action.DialogueAction;
import de.erethon.questsxl.component.action.DisplayLocationMarkerAction;
import de.erethon.questsxl.component.action.DummyAction;
import de.erethon.questsxl.component.action.GiveItemAction;
import de.erethon.questsxl.component.action.HideIBCAction;
import de.erethon.questsxl.component.action.ModifyAttributeAction;
import de.erethon.questsxl.component.action.ObjectiveDisplayTextAction;
import de.erethon.questsxl.component.action.EnterInstanceAction;
import de.erethon.questsxl.component.action.ExitInstanceAction;
import de.erethon.questsxl.component.action.PasteSchematicAction;
import de.erethon.questsxl.component.action.PermissionAction;
import de.erethon.questsxl.component.action.PlayAnimationAction;
import de.erethon.questsxl.component.action.PlayCutsceneAction;
import de.erethon.questsxl.component.action.PlaySoundAction;
import de.erethon.questsxl.component.action.QAction;
import de.erethon.questsxl.component.action.RemoveItemAction;
import de.erethon.questsxl.component.action.StartQuestAction;
import de.erethon.questsxl.component.action.RemoveQuestAction;
import de.erethon.questsxl.component.action.RepeatAction;
import de.erethon.questsxl.component.action.ResetIBCAction;
import de.erethon.questsxl.component.action.RunAsAction;
import de.erethon.questsxl.component.action.RunCommandAction;
import de.erethon.questsxl.component.action.ScoreAction;
import de.erethon.questsxl.component.action.SendMessageAction;
import de.erethon.questsxl.component.action.SendTitleAction;
import de.erethon.questsxl.component.action.SetBlockAction;
import de.erethon.questsxl.component.action.SetTrackedEventAction;
import de.erethon.questsxl.component.action.SetTrackedQuestAction;
import de.erethon.questsxl.component.action.ShowIBCAction;
import de.erethon.questsxl.component.action.StageAction;
import de.erethon.questsxl.component.action.StartEventAction;
import de.erethon.questsxl.component.action.StopEventAction;
import de.erethon.questsxl.component.action.TalkAction;
import de.erethon.questsxl.component.action.TeleportPlayerAction;
import de.erethon.questsxl.component.action.VelocityAction;
import de.erethon.questsxl.component.action.ResetInstanceAction;
import de.erethon.questsxl.component.action.SetInstanceBlockAction;
import de.erethon.questsxl.component.condition.InInstanceCondition;
import de.erethon.questsxl.component.condition.InstanceBlockCondition;
import de.erethon.questsxl.component.condition.ActiveQuestCondition;
import de.erethon.questsxl.component.condition.AttributeCondition;
import de.erethon.questsxl.component.condition.CompletedQuestCondition;
import de.erethon.questsxl.component.condition.EventRangeCondition;
import de.erethon.questsxl.component.condition.EventStateCondition;
import de.erethon.questsxl.component.condition.EventScoreCondition;
import de.erethon.questsxl.component.condition.FireCondition;
import de.erethon.questsxl.component.condition.FreezingCondition;
import de.erethon.questsxl.component.condition.GlobalScoreCondition;
import de.erethon.questsxl.component.condition.GroupSizeCondition;
import de.erethon.questsxl.component.condition.HealthCondition;
import de.erethon.questsxl.component.condition.IdleCondition;
import de.erethon.questsxl.component.condition.InventoryCondition;
import de.erethon.questsxl.component.condition.InvertedCondition;
import de.erethon.questsxl.component.condition.ItemInHandCondition;
import de.erethon.questsxl.component.condition.JobCondition;
import de.erethon.questsxl.component.condition.LevelCondition;
import de.erethon.questsxl.component.condition.LocationCondition;
import de.erethon.questsxl.component.condition.LookingAtCondition;
import de.erethon.questsxl.component.condition.MinecraftTimeCondition;
import de.erethon.questsxl.component.condition.MountedCondition;
import de.erethon.questsxl.component.condition.PassengersCondition;
import de.erethon.questsxl.component.condition.PermissionCondition;
import de.erethon.questsxl.component.condition.PlayerScoreCondition;
import de.erethon.questsxl.component.condition.PlayersInRangeCondition;
import de.erethon.questsxl.component.condition.QCondition;
import de.erethon.questsxl.component.condition.RainCondition;
import de.erethon.questsxl.component.condition.RegionCondition;
import de.erethon.questsxl.component.condition.SneakingCondition;
import de.erethon.questsxl.component.condition.SprintingCondition;
import de.erethon.questsxl.component.condition.StageCondition;
import de.erethon.questsxl.component.condition.TimeCondition;
import de.erethon.questsxl.component.condition.VariableCondition;
import de.erethon.questsxl.component.condition.VelocityCondition;
import de.erethon.questsxl.component.condition.WetCondition;
import de.erethon.questsxl.component.objective.BlockInteractObjective;
import de.erethon.questsxl.component.objective.BreakBlockObjective;
import de.erethon.questsxl.component.objective.BreedObjective;
import de.erethon.questsxl.component.objective.ChatObjective;
import de.erethon.questsxl.component.objective.CompleteEventObjective;
import de.erethon.questsxl.component.objective.CompleteQuestObjective;
import de.erethon.questsxl.component.objective.ConsumeItemObjective;
import de.erethon.questsxl.component.objective.DeathObjective;
import de.erethon.questsxl.component.objective.DropItemObjective;
import de.erethon.questsxl.component.objective.EnterRegionObjective;
import de.erethon.questsxl.component.objective.EntityInteractObjective;
import de.erethon.questsxl.component.objective.ExperienceObjective;
import de.erethon.questsxl.component.objective.FeedMobObjective;
import de.erethon.questsxl.component.objective.ImpossibleObjective;
import de.erethon.questsxl.component.objective.InstantObjective;
import de.erethon.questsxl.component.objective.ItemPickupObjective;
import de.erethon.questsxl.component.objective.ItemPlaceInContainerObjective;
import de.erethon.questsxl.component.objective.ItemUseObjective;
import de.erethon.questsxl.component.objective.JobCraftItemObjective;
import de.erethon.questsxl.component.objective.JumpObjective;
import de.erethon.questsxl.component.objective.KillPlayerObjective;
import de.erethon.questsxl.component.objective.LeaveRegionObjective;
import de.erethon.questsxl.component.objective.LocationObjective;
import de.erethon.questsxl.component.objective.LoginObjective;
import de.erethon.questsxl.component.objective.QObjective;
import de.erethon.questsxl.component.objective.ServerCommandObjective;
import de.erethon.questsxl.component.objective.SignEditObjective;
import de.erethon.questsxl.component.objective.SleepObjective;
import de.erethon.questsxl.component.objective.SneakObjective;
import de.erethon.questsxl.component.objective.TakeDamageObjective;
import de.erethon.questsxl.component.objective.TimerObjective;
import de.erethon.questsxl.component.objective.WaitObjective;
import de.erethon.questsxl.error.FriendlyError;

import java.util.logging.Level;

public class QRegistries {

    private static final QuestsXL qxl = QuestsXL.get();

    public static final QRegistry<QAction> ACTIONS = registry("action");
    public static final QRegistry<QCondition> CONDITIONS = registry("condition");
    public static final QRegistry<QObjective> OBJECTIVES = registry("objective");

    private static <T extends QComponent> QRegistry<T> registry(String category) {
        return new QRegistry<>((id, failure) -> reportRegistrationFailure(category, id, failure));
    }

    private static void reportRegistrationFailure(String category, String id, Throwable failure) {
        String message = failure.getMessage() == null ? failure.getClass().getSimpleName() : failure.getMessage();
        qxl.getLogger().log(Level.SEVERE, "Failed to register " + category + " component '" + id
                + "'; this component will be unavailable, but QuestsXL startup will continue.", failure);
        qxl.getErrors().add(new FriendlyError("Component registry - " + category + "/" + id,
                "Component registration failed", message,
                "Fix or update the component. Content using it will be rejected during validation."));
    }

    public static void init() {
        QuestsXL.log("Initializing QRegistries...");
        initActions();
        QuestsXL.log("Initialised " + ACTIONS.size() + " actions.");
        initConditions();
        QuestsXL.log("Initialised " + CONDITIONS.size() + " conditions.");
        initObjectives();
        QuestsXL.log("Initialised " + OBJECTIVES.size() + " objectives.");
        QuestsXL.log("Successfully initialised all QRegistries.");
    }

    private static void initActions() {
        ACTIONS.register("event_participation", AddEventParticipationAction::new);
        ACTIONS.register("delay", DelayAction::new);
        ACTIONS.register("display_marker", DisplayLocationMarkerAction::new);
        ACTIONS.register("dummy", DummyAction::new);
        ACTIONS.register("give_item", GiveItemAction::new);
        ACTIONS.register("hide_ibc", HideIBCAction::new);
        ACTIONS.register("modify_attribute", ModifyAttributeAction::new);
        ACTIONS.register("objective_display", ObjectiveDisplayTextAction::new);
        ACTIONS.register("give_experience", de.erethon.questsxl.component.action.GiveExperienceAction::new);
        ACTIONS.register("mastery_point", de.erethon.questsxl.component.action.MasteryPointAction::new);
        ACTIONS.register("trait_trial", de.erethon.questsxl.component.action.TraitTrialAction::new);
        ACTIONS.register("travel_look", de.erethon.questsxl.component.action.TravelLookAction::new);
        ACTIONS.register("complete_tutorial", de.erethon.questsxl.component.action.CompleteTutorialAction::new);
        ACTIONS.register("track_location", de.erethon.questsxl.component.action.TrackLocationAction::new);
        ACTIONS.register("permission", PermissionAction::new);
        ACTIONS.register("play_animation", PlayAnimationAction::new);
        ACTIONS.register("play_dialogue", DialogueAction::new);
        ACTIONS.register("play_cutscene", PlayCutsceneAction::new);
        ACTIONS.register("play_sound", PlaySoundAction::new);
        ACTIONS.register("remove_item", RemoveItemAction::new);
        ACTIONS.register("remove_quest", RemoveQuestAction::new);
        ACTIONS.register("repeat", RepeatAction::new);
        ACTIONS.register("reset_ibc", ResetIBCAction::new);
        ACTIONS.register("run_as", RunAsAction::new);
        ACTIONS.register("command", RunCommandAction::new);
        ACTIONS.register("run_command", RunCommandAction::new); // Alias
        ACTIONS.register("score", ScoreAction::new);
        ACTIONS.register("message", SendMessageAction::new);
        ACTIONS.register("title", SendTitleAction::new);
        ACTIONS.register("enter_combat_mode", de.erethon.questsxl.component.action.EnterCombatModeAction::new);
        ACTIONS.register("leave_combat_mode", de.erethon.questsxl.component.action.LeaveCombatModeAction::new);
        ACTIONS.register("place_scenery", de.erethon.questsxl.component.action.PlaceSceneryAction::new);
        ACTIONS.register("set_block", SetBlockAction::new);
        ACTIONS.register("set_tracked_event", SetTrackedEventAction::new);
        ACTIONS.register("set_tracked_quest", SetTrackedQuestAction::new);
        ACTIONS.register("show_ibc", ShowIBCAction::new);
        ACTIONS.register("stage", StageAction::new);
        ACTIONS.register("start_event", StartEventAction::new);
        ACTIONS.register("start_quest", StartQuestAction::new);
        ACTIONS.register("stop_event", StopEventAction::new);
        ACTIONS.register("talk", TalkAction::new);
        ACTIONS.register("teleport", TeleportPlayerAction::new);
        ACTIONS.register("velocity", VelocityAction::new);

        // Instance system actions
        ACTIONS.register("enter_instance", EnterInstanceAction::new);
        ACTIONS.register("exit_instance", ExitInstanceAction::new);
        ACTIONS.register("reset_instance", ResetInstanceAction::new);
        ACTIONS.register("set_instance_block", SetInstanceBlockAction::new);

        if (qxl.isWEEnabled()) {
            QuestsXL.log("Found WorldEdit, enabling WorldEdit actions.");
            ACTIONS.register("paste_schematic", PasteSchematicAction::new);
        }
    }

    private static void initConditions() {
        CONDITIONS.register("active_quest", ActiveQuestCondition::new);
        CONDITIONS.register("attribute", AttributeCondition::new);
        CONDITIONS.register("completed_quest", CompletedQuestCondition::new);
        CONDITIONS.register("event_range", EventRangeCondition::new);
        CONDITIONS.register("event_state", EventStateCondition::new);
        CONDITIONS.register("fire", FireCondition::new);
        CONDITIONS.register("freezing", FreezingCondition::new);
        CONDITIONS.register("event_score", EventScoreCondition::new);
        CONDITIONS.register("global_score", GlobalScoreCondition::new);
        CONDITIONS.register("health", HealthCondition::new);
        CONDITIONS.register("idle", IdleCondition::new);
        CONDITIONS.register("inventory_contains", InventoryCondition::new);
        CONDITIONS.register("inverted", InvertedCondition::new);
        CONDITIONS.register("item_in_hand", ItemInHandCondition::new);
        CONDITIONS.register("job", JobCondition::new);
        CONDITIONS.register("level", LevelCondition::new);
        CONDITIONS.register("location", LocationCondition::new);
        CONDITIONS.register("looking_at", LookingAtCondition::new);
        CONDITIONS.register("minecraft_time", MinecraftTimeCondition::new);
        CONDITIONS.register("mounted", MountedCondition::new);
        CONDITIONS.register("passengers", PassengersCondition::new);
        CONDITIONS.register("permission", PermissionCondition::new);
        CONDITIONS.register("player_score", PlayerScoreCondition::new);
        CONDITIONS.register("players_in_range", PlayersInRangeCondition::new);
        CONDITIONS.register("rain", RainCondition::new);
        CONDITIONS.register("region", RegionCondition::new);
        CONDITIONS.register("sneaking", SneakingCondition::new);
        CONDITIONS.register("sprinting", SprintingCondition::new);
        CONDITIONS.register("stage", StageCondition::new);
        CONDITIONS.register("time", TimeCondition::new);
        CONDITIONS.register("velocity", VelocityCondition::new);
        CONDITIONS.register("variable", VariableCondition::new);
        CONDITIONS.register("wet", WetCondition::new);

        // Instance system conditions
        CONDITIONS.register("in_instance", InInstanceCondition::new);
        CONDITIONS.register("instance_block", InstanceBlockCondition::new);

        if (qxl.isAergiaEnabled()) {
            QuestsXL.log("Found Aergia, enabling Aergia conditions.");
            CONDITIONS.register("group_size", GroupSizeCondition::new);
        }
    }

    private static void initObjectives() {
        OBJECTIVES.register("block_interact", BlockInteractObjective::new);
        OBJECTIVES.register("breed", BreedObjective::new);
        OBJECTIVES.register("chat", ChatObjective::new);
        OBJECTIVES.register("death", DeathObjective::new);
        OBJECTIVES.register("enter_region", EnterRegionObjective::new);
        OBJECTIVES.register("entity_interact", EntityInteractObjective::new);
        OBJECTIVES.register("complete_event", CompleteEventObjective::new);
        OBJECTIVES.register("complete_quest", CompleteQuestObjective::new);
        OBJECTIVES.register("experience", ExperienceObjective::new);
        OBJECTIVES.register("feed_mob", FeedMobObjective::new);
        OBJECTIVES.register("impossible", ImpossibleObjective::new);
        OBJECTIVES.register("instant", InstantObjective::new);
        OBJECTIVES.register("kill_player", KillPlayerObjective::new);
        OBJECTIVES.register("jump", JumpObjective::new);
        OBJECTIVES.register("combat_mode", de.erethon.questsxl.component.objective.CombatModeObjective::new);
        OBJECTIVES.register("dodge", de.erethon.questsxl.component.objective.DodgeObjective::new);
        OBJECTIVES.register("cast_skill", de.erethon.questsxl.component.objective.CastSkillObjective::new);
        OBJECTIVES.register("leave_region", LeaveRegionObjective::new);
        OBJECTIVES.register("location", LocationObjective::new);
        OBJECTIVES.register("login", LoginObjective::new);
        OBJECTIVES.register("server_command", ServerCommandObjective::new);
        OBJECTIVES.register("sign_edit", SignEditObjective::new);
        OBJECTIVES.register("sleep", SleepObjective::new);
        OBJECTIVES.register("sneak", SneakObjective::new);
        OBJECTIVES.register("take_damage", TakeDamageObjective::new);
        OBJECTIVES.register("timer", TimerObjective::new);
        OBJECTIVES.register("use_prop", de.erethon.questsxl.component.objective.UsePropObjective::new);
        OBJECTIVES.register("wait", WaitObjective::new);
        if (qxl.isHephaestusEnabled()) {
            QuestsXL.log("Found Hephaestus, enabling Hephaestus objectives.");
            OBJECTIVES.register("catch_fish", de.erethon.questsxl.component.objective.CatchFishObjective::new);
            OBJECTIVES.register("consume_item", ConsumeItemObjective::new);
            OBJECTIVES.register("break_block", BreakBlockObjective::new);
            OBJECTIVES.register("job_craft_item", JobCraftItemObjective::new);
            OBJECTIVES.register("drop_item", DropItemObjective::new);
            OBJECTIVES.register("pickup_item", ItemPickupObjective::new);
            OBJECTIVES.register("place_item", ItemPlaceInContainerObjective::new);
            OBJECTIVES.register("use_item", ItemUseObjective::new);
        }
    }
}
