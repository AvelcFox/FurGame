package com.puffspark.furgame.mixin;

import com.puffspark.furgame.item.TacticalItemManager;
import com.puffspark.furgame.race.RaceArtifactManager;
import net.minecraft.entity.ItemEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Prevents dropping locked items (Recall Scroll, Glyph Core, Race Artifact) via Q or GUI.
 */
@Mixin(PlayerEntity.class)
public abstract class PlayerEntityMixin {
    @Inject(method = "dropItem(Lnet/minecraft/item/ItemStack;ZZ)Lnet/minecraft/entity/ItemEntity;", at = @At("HEAD"), cancellable = true)
    private void furgame$preventDropLocked(ItemStack stack, boolean throwRandomly, boolean retainOwnership, CallbackInfoReturnable<ItemEntity> cir) {
        if (stack != null && (TacticalItemManager.isLockedItem(stack) 
                || RaceArtifactManager.isRaceArtifact(stack) 
                || com.puffspark.furgame.lobby.LobbyGuiManager.isLobbyItem(stack))) {
            cir.setReturnValue(null);
        }
    }
}
