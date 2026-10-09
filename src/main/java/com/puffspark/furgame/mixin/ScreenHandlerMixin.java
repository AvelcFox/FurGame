package com.puffspark.furgame.mixin;

import com.puffspark.furgame.FurGameServer;
import com.puffspark.furgame.item.TacticalItemManager;
import com.puffspark.furgame.lobby.LobbyGuiManager;
import com.puffspark.furgame.race.RaceArtifactManager;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.network.packet.s2c.play.CloseScreenS2CPacket;
import net.minecraft.network.packet.s2c.play.ScreenHandlerSlotUpdateS2CPacket;
import net.minecraft.screen.ScreenHandler;
import net.minecraft.screen.slot.Slot;
import net.minecraft.screen.slot.SlotActionType;
import net.minecraft.server.network.ServerPlayerEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Intercepts slot clicks on locked items (Recall Scroll, Glyph Core, Race Artifact, Lobby Items)
 * in all screens (player inventory, chests, crafting, etc.) to:
 * 1. Prevent moving, dragging, dropping, or swapping them.
 * 2. Force-resynchronize client slot state and cursor stack to prevent ghost items and desync.
 * 3. Execute their corresponding action as interactive GUI buttons!
 */
@Mixin(ScreenHandler.class)
public abstract class ScreenHandlerMixin {
    @Shadow
    public abstract Slot getSlot(int index);

    @Shadow
    public abstract ItemStack getCursorStack();

    @Inject(method = "onSlotClick", at = @At("HEAD"), cancellable = true)
    private void furgame$onSlotClick(int slotIndex, int button, SlotActionType actionType, PlayerEntity player, CallbackInfo ci) {
        if (!(player instanceof ServerPlayerEntity spe)) return;
        ScreenHandler handler = (ScreenHandler) (Object) this;

        // 1. Check if cursor holds a locked item (clear cursor, resync, and trigger)
        ItemStack cursor = this.getCursorStack();
        if (cursor != null && !cursor.isEmpty() && (TacticalItemManager.isLockedItem(cursor) || RaceArtifactManager.isRaceArtifact(cursor) || LobbyGuiManager.isLobbyItem(cursor))) {
            ci.cancel();
            spe.networkHandler.sendPacket(new ScreenHandlerSlotUpdateS2CPacket(
                ScreenHandlerSlotUpdateS2CPacket.UPDATE_CURSOR_SYNC_ID, handler.nextRevision(), -1, ItemStack.EMPTY
            ));
            handler.syncState();
            spe.playerScreenHandler.syncState();
            FurGameServer serverInstance = FurGameServer.getInstance();
            if (serverInstance != null) {
                serverInstance.handleInventoryButtonClick(spe, null, cursor, button, actionType);
            }
            return;
        }

        // 2. Check hotbar swap (actionType == SWAP with number keys 1..9 or F)
        if (actionType == SlotActionType.SWAP && button >= 0 && button < 9) {
            ItemStack hotbarStack = spe.getInventory().getStack(button);
            Slot targetSlot = (slotIndex >= 0 && slotIndex < handler.slots.size()) ? this.getSlot(slotIndex) : null;
            ItemStack slotStack = targetSlot != null ? targetSlot.getStack() : ItemStack.EMPTY;

            boolean targetIsLocked = slotStack != null && !slotStack.isEmpty() &&
                (TacticalItemManager.isLockedItem(slotStack) || RaceArtifactManager.isRaceArtifact(slotStack) || LobbyGuiManager.isLobbyItem(slotStack));
            boolean hotbarIsLocked = hotbarStack != null && !hotbarStack.isEmpty() &&
                (TacticalItemManager.isLockedItem(hotbarStack) || RaceArtifactManager.isRaceArtifact(hotbarStack) || LobbyGuiManager.isLobbyItem(hotbarStack));

            if (targetIsLocked || hotbarIsLocked) {
                ci.cancel();
                if (targetSlot != null) {
                    spe.networkHandler.sendPacket(new ScreenHandlerSlotUpdateS2CPacket(
                        handler.syncId, handler.nextRevision(), slotIndex, slotStack.copy()
                    ));
                }
                spe.networkHandler.sendPacket(new ScreenHandlerSlotUpdateS2CPacket(
                    ScreenHandlerSlotUpdateS2CPacket.UPDATE_CURSOR_SYNC_ID, handler.nextRevision(), -1, ItemStack.EMPTY
                ));
                handler.syncState();
                spe.playerScreenHandler.syncState();

                ItemStack triggerStack = targetIsLocked ? slotStack : hotbarStack;
                FurGameServer serverInstance = FurGameServer.getInstance();
                if (serverInstance != null) {
                    serverInstance.handleInventoryButtonClick(spe, targetSlot, triggerStack, button, actionType);
                }
                return;
            }
        }

        if (slotIndex < 0 || slotIndex >= handler.slots.size()) return;

        Slot slot = this.getSlot(slotIndex);
        if (slot == null) return;
        ItemStack stack = slot.getStack();
        if (stack == null || stack.isEmpty()) return;

        // 3. Check if clicked stack is a locked button item
        if (TacticalItemManager.isLockedItem(stack) || RaceArtifactManager.isRaceArtifact(stack) || LobbyGuiManager.isLobbyItem(stack)) {
            ci.cancel();

            // Resync clicked slot to client
            spe.networkHandler.sendPacket(new ScreenHandlerSlotUpdateS2CPacket(
                handler.syncId, handler.nextRevision(), slotIndex, stack.copy()
            ));

            // Clear client cursor stack
            spe.networkHandler.sendPacket(new ScreenHandlerSlotUpdateS2CPacket(
                ScreenHandlerSlotUpdateS2CPacket.UPDATE_CURSOR_SYNC_ID, handler.nextRevision(), -1, ItemStack.EMPTY
            ));

            // Only send CloseScreenS2CPacket for external container screens (syncId > 0), NOT for player inventory (syncId == 0)
            if (handler.syncId > 0) {
                spe.networkHandler.sendPacket(new CloseScreenS2CPacket(handler.syncId));
                spe.closeHandledScreen();
            }

            // Execute button action
            FurGameServer serverInstance = FurGameServer.getInstance();
            if (serverInstance != null) {
                serverInstance.handleInventoryButtonClick(spe, slot, stack, button, actionType);
            }

            handler.syncState();
            spe.playerScreenHandler.syncState();
        }
    }
}
