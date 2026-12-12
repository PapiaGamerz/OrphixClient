package com.orphix.client.mixin;

import com.orphix.client.OrphixConfig;
import com.orphix.client.screen.OrphixMenuScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** Shows the ORPHIX main menu wherever the game would open the vanilla title screen. */
@Mixin(Minecraft.class)
public class GuiMixin {
    @ModifyVariable(method = "setScreen", at = @At("HEAD"), argsOnly = true)
    private Screen orphix$menu(Screen screen) {
        if (screen instanceof TitleScreen && OrphixConfig.get().customMainMenu) return new OrphixMenuScreen();
        return screen;
    }
}
