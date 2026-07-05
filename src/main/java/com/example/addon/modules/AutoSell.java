package com.example.addon.modules;

import com.example.addon.AddonTemplate;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.settings.BoolSetting;
import meteordevelopment.meteorclient.settings.EnumSetting;
import meteordevelopment.meteorclient.settings.IntSetting;
import meteordevelopment.meteorclient.settings.Setting;
import meteordevelopment.meteorclient.settings.SettingGroup;
import meteordevelopment.meteorclient.settings.StringSetting;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.systems.modules.Modules;
import meteordevelopment.meteorclient.systems.modules.misc.InventoryTweaks;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;

public class AutoSell extends Module {
    public enum Action {
        Dump, // Move the player's inventory into the open container (the "Drop" button).
        Steal // Move the container's contents into the player's inventory (the "Steal" button).
    }

    private final SettingGroup sgGeneral = settings.getDefaultGroup();

    private final Setting<String> command = sgGeneral.add(new StringSetting.Builder()
        .name("command")
        .description("Command to run to open the sell chest/GUI. Leave blank to use an already open container.")
        .defaultValue("/sell")
        .build()
    );

    private final Setting<Action> action = sgGeneral.add(new EnumSetting.Builder<Action>()
        .name("action")
        .description("Dump moves your inventory into the container (drop button). Steal takes the container's items (steal button).")
        .defaultValue(Action.Dump)
        .build()
    );

    private final Setting<Integer> delayTicks = sgGeneral.add(new IntSetting.Builder()
        .name("delay-ticks")
        .description("Ticks to wait after the GUI opens before dumping. 20 ticks = 1 second.")
        .defaultValue(3)
        .min(0)
        .sliderRange(0, 20)
        .build()
    );

    private final Setting<Integer> timeoutTicks = sgGeneral.add(new IntSetting.Builder()
        .name("timeout-ticks")
        .description("Stops trying if the sell GUI does not open.")
        .defaultValue(60)
        .min(5)
        .sliderRange(5, 200)
        .build()
    );

    private final Setting<Boolean> closeAfter = sgGeneral.add(new BoolSetting.Builder()
        .name("close-after")
        .description("Closes the GUI once the transfer is done.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Integer> closeDelayTicks = sgGeneral.add(new IntSetting.Builder()
        .name("close-delay-ticks")
        .description("Ticks to wait after starting the transfer before closing, so every item has time to move. 20 ticks = 1 second.")
        .defaultValue(40)
        .min(0)
        .sliderRange(0, 200)
        .visible(closeAfter::get)
        .build()
    );

    private int ticks;
    private boolean commandSent;
    private boolean triggered;

    public AutoSell() {
        super(AddonTemplate.CATEGORY, "auto-sell", "Opens a sell chest, then dumps your inventory into it using Meteor's Inventory Tweaks drop/steal logic.");
    }

    @Override
    public void onActivate() {
        ticks = 0;
        commandSent = false;
        triggered = false;
    }

    @EventHandler
    private void onTick(TickEvent.Post event) {
        if (mc.player == null || mc.level == null || mc.gameMode == null) {
            toggle();
            return;
        }

        ticks++;

        // 1. Send the command that opens the sell chest once (if configured).
        if (!commandSent) {
            String cmd = command.get().trim();

            if (!cmd.isEmpty()) {
                // sendCommand expects no leading slash.
                if (cmd.startsWith("/")) cmd = cmd.substring(1);
                mc.player.connection.sendCommand(cmd);
            }

            commandSent = true;
            ticks = 0;
            return;
        }

        // 2. Wait until a container screen is open.
        if (!(mc.screen instanceof AbstractContainerScreen<?>)) {
            if (ticks >= timeoutTicks.get()) {
                warning("No container opened within the timeout.");
                toggle();
            }
            return;
        }

        // 3. Give the server GUI a few ticks to be fully ready.
        if (!triggered) {
            if (ticks < delayTicks.get()) return;

            InventoryTweaks tweaks = Modules.get().get(InventoryTweaks.class);
            if (tweaks == null) {
                error("Inventory Tweaks module not found.");
                toggle();
                return;
            }

            // Reuse Meteor's built-in drop/steal buttons. These run asynchronously and
            // respect the Inventory Tweaks dump/steal item filters.
            switch (action.get()) {
                case Dump -> tweaks.dump(mc.player.containerMenu);
                case Steal -> tweaks.steal(mc.player.containerMenu);
            }

            triggered = true;
            ticks = 0;
            return;
        }

        // 4. The transfer runs on a background thread with per-slot delays, so wait
        //    before closing — closing early aborts it partway through.
        if (!closeAfter.get()) {
            toggle();
            return;
        }

        if (ticks >= closeDelayTicks.get()) {
            mc.player.closeContainer();
            toggle();
        }
    }
}
