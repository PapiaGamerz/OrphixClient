package com.orphix.client.mixin;

import com.orphix.client.OrphixConfig;
import com.orphix.client.screen.OrphixMenuScreen;
import com.orphix.client.screen.OrphixPauseScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** Replaces the vanilla title screen and pause screen with ORPHIX versions. */
@Mixin(Minecraft.class)
public class GuiMixin {
    @ModifyVariable(method = "setScreen", at = @At("HEAD"), argsOnly = true)
    private Screen orphix$menu(Screen screen) {
        if (screen instanceof TitleScreen && OrphixConfig.get().customMainMenu) return new OrphixMenuScreen();
        if (screen instanceof PauseScreen && OrphixConfig.get().customMainMenu) return new OrphixPauseScreen();
        return screen;
    }
}
