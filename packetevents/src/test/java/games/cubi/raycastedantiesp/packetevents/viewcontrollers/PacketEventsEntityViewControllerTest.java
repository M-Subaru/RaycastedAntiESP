/*
 * SPDX-License-Identifier: AGPL-3.0-only
 * Copyright © 2026 Cubicake.
 * This file is part of RaycastedAntiESP.
 * RaycastedAntiESP is free software: you can redistribute it and/or modify it under the terms of the GNU Affero General Public License v3.0 only, which can be accessed at https://www.gnu.org/licenses/agpl-3.0.html.
 * See README.md for warranty disclaimer and further information.
 */

package games.cubi.raycastedantiesp.packetevents.viewcontrollers;

import com.github.retrooper.packetevents.protocol.entity.data.EntityData;
import com.github.retrooper.packetevents.protocol.entity.pose.EntityPose;
import games.cubi.raycastedantiesp.core.view.EntityViewTransition;
import games.cubi.raycastedantiesp.packetevents.tracked.PacketEventsEntity;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static games.cubi.raycastedantiesp.core.tracked.NettyEntity.NO_LEASHER;
import static games.cubi.raycastedantiesp.packetevents.viewcontrollers.PacketEventsEntityViewController.ClientTransitionAction.DESTROY;
import static games.cubi.raycastedantiesp.packetevents.viewcontrollers.PacketEventsEntityViewController.ClientTransitionAction.NONE;
import static games.cubi.raycastedantiesp.packetevents.viewcontrollers.PacketEventsEntityViewController.ClientTransitionAction.SPAWN_AND_SYNC;
import static games.cubi.raycastedantiesp.packetevents.viewcontrollers.PacketEventsEntityViewController.ClientTransitionAction.SYNC;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PacketEventsEntityViewControllerTest {
    @Test
    void retainingSeenEntitySuppressesHideWithoutDestroying() {
        assertEquals(NONE, PacketEventsEntityViewController.resolveClientTransitionAction(
                EntityViewTransition.Type.HIDE, true, true));
        assertEquals(SYNC, PacketEventsEntityViewController.resolveClientTransitionAction(
                EntityViewTransition.Type.SHOW, true, true));
    }

    @Test
    void disablingRetentionUsesDestroyAndRespawn() {
        assertEquals(DESTROY, PacketEventsEntityViewController.resolveClientTransitionAction(
                EntityViewTransition.Type.HIDE, true, false));
        assertEquals(SPAWN_AND_SYNC, PacketEventsEntityViewController.resolveClientTransitionAction(
                EntityViewTransition.Type.SHOW, false, false));
    }

    @Test
    void unseenEntityIsNeverDestroyedAndRequiresFirstSpawn() {
        assertEquals(NONE, PacketEventsEntityViewController.resolveClientTransitionAction(
                EntityViewTransition.Type.HIDE, false, true));
        assertEquals(SPAWN_AND_SYNC, PacketEventsEntityViewController.resolveClientTransitionAction(
                EntityViewTransition.Type.SHOW, false, true));
    }

    @Test
    void forgetTransitionDoesNotWriteClientPackets() {
        assertEquals(NONE, PacketEventsEntityViewController.resolveClientTransitionAction(
                EntityViewTransition.Type.FORGET, true, false));
    }

    @Test
    void staleVisibilityTransitionsAreIgnored() {
        assertFalse(PacketEventsEntityViewController.transitionMatchesCurrentVisibility(
                EntityViewTransition.Type.SHOW, false));
        assertFalse(PacketEventsEntityViewController.transitionMatchesCurrentVisibility(
                EntityViewTransition.Type.HIDE, true));
        assertTrue(PacketEventsEntityViewController.transitionMatchesCurrentVisibility(
                EntityViewTransition.Type.SHOW, true));
        assertTrue(PacketEventsEntityViewController.transitionMatchesCurrentVisibility(
                EntityViewTransition.Type.HIDE, false));
    }

    @Test
    void sharedEntityFlagsUpdateSneakingAndGlowingState() {
        PacketEventsEntity entity = entity();

        PacketEventsEntityViewController.applyTrackedMetadata(entity, List.of(
                new EntityData<>(0, null, (byte) 0x42)
        ));

        assertTrue(entity.sneaking());
        assertTrue(entity.glowing());

        PacketEventsEntityViewController.applyTrackedMetadata(entity, List.of(
                new EntityData<>(0, null, (byte) 0)
        ));

        assertFalse(entity.sneaking());
        assertFalse(entity.glowing());
    }

    @Test
    void metadataWithoutSharedFlagsPreservesTrackedState() {
        PacketEventsEntity entity = entity();
        entity.setSneaking(true);
        entity.setGlowing(true);

        PacketEventsEntityViewController.applyTrackedMetadata(entity, List.of(
                new EntityData<>(1, null, (byte) 0)
        ));

        assertTrue(entity.sneaking());
        assertTrue(entity.glowing());
    }

    @Test
    void crouchingPoseMarksCrouchedWithoutTheSneakKey() {
        PacketEventsEntity entity = entity();
        PacketEventsEntityViewController.applyTrackedMetadata(entity, List.of(new EntityData<>(6, null, EntityPose.CROUCHING)));
        assertTrue(entity.crouched());
        assertFalse(entity.sneaking());
        PacketEventsEntityViewController.applyTrackedMetadata(entity, List.of(new EntityData<>(6, null, EntityPose.STANDING)));
        assertFalse(entity.crouched());
    }

    @Test
    void crawlingIsCrouchedAndSwimmingIsNot() {
        PacketEventsEntity entity = entity();
        PacketEventsEntityViewController.applyTrackedMetadata(entity, List.of(new EntityData<>(6, null, EntityPose.SWIMMING)));
        assertTrue(entity.crouched());
        assertTrue(entity.lowPose());
        PacketEventsEntityViewController.applyTrackedMetadata(entity, List.of(new EntityData<>(0, null, (byte) 0x10)));
        assertFalse(entity.crouched());
        assertTrue(entity.lowPose());
        PacketEventsEntityViewController.applyTrackedMetadata(entity, List.of(new EntityData<>(6, null, EntityPose.STANDING)));
        assertFalse(entity.lowPose());
    }

    @Test
    void crouchedPlayerIsSentWithTheSneakFlag() {
        PacketEventsEntity entity = entity();
        List<EntityData<?>> both = List.of(new EntityData<>(0, null, (byte) 0x40), new EntityData<>(6, null, EntityPose.CROUCHING));
        List<EntityData<?>> sent = sendToViewer(entity, both);
        assertEquals((byte) 0x42, sent.get(0).getValue());
        assertEquals(EntityPose.CROUCHING, sent.get(1).getValue());
        assertEquals(0x40, entity.sharedFlags());
        assertFalse(entity.sneaking());

        sent = sendToViewer(entity, List.of(new EntityData<>(6, null, EntityPose.CROUCHING)));
        assertEquals(0, sent.get(0).getIndex());
        assertEquals((byte) 0x42, sent.get(0).getValue());

        sent = sendToViewer(entity, List.of(new EntityData<>(0, null, (byte) 0)));
        assertEquals((byte) 0x02, sent.get(0).getValue());

        sent = sendToViewer(entity, List.of(new EntityData<>(6, null, EntityPose.STANDING)));
        assertEquals(0, sent.get(0).getIndex());
        assertEquals((byte) 0, sent.get(0).getValue());
    }

    @Test
    void crawlingPlayerIsSentWithTheSneakFlagAndSwimmerIsNot() {
        PacketEventsEntity entity = entity();
        assertEquals((byte) 0x02, sendToViewer(entity, List.of(new EntityData<>(6, null, EntityPose.SWIMMING))).get(0).getValue());
        List<EntityData<?>> swimmer = List.of(new EntityData<>(0, null, (byte) 0x10));
        assertEquals((byte) 0x10, sendToViewer(entity, swimmer).get(0).getValue());
    }

    @Test
    void otherEntitiesAndOtherDataAreNotRewritten() {
        PacketEventsEntity entity = entity();
        List<EntityData<?>> crouching = List.of(new EntityData<>(6, null, EntityPose.CROUCHING));
        PacketEventsEntityViewController.applyTrackedMetadata(entity, crouching);
        assertNull(PacketEventsEntityViewController.crouchedSneakFlagRewrite(crouching, entity, 1, null));
        assertNull(PacketEventsEntityViewController.crouchedSneakFlagRewrite(List.of(new EntityData<>(9, null, 20f)), entity, 0, null));

        PacketEventsEntity self = new PacketEventsEntity(null, 0, 0, 0, 1, UUID.randomUUID(), true, 0, true);
        PacketEventsEntityViewController.applyTrackedMetadata(self, crouching);
        assertNull(PacketEventsEntityViewController.crouchedSneakFlagRewrite(crouching, self, 0, null));

        List<EntityData<?>> keyHeld = List.of(new EntityData<>(0, null, (byte) 0x02));
        PacketEventsEntityViewController.applyTrackedMetadata(entity, keyHeld);
        assertNull(PacketEventsEntityViewController.crouchedSneakFlagRewrite(keyHeld, entity, 0, null));
    }

    private static List<EntityData<?>> sendToViewer(PacketEventsEntity entity, List<EntityData<?>> metadata) {
        PacketEventsEntityViewController.applyTrackedMetadata(entity, metadata);
        List<EntityData<?>> rewritten = PacketEventsEntityViewController.crouchedSneakFlagRewrite(metadata, entity, 0, null);
        return rewritten == null ? metadata : rewritten;
    }

    private static PacketEventsEntity entity() {
        return new PacketEventsEntity(null, 0, 0, 0, 1, UUID.randomUUID(), false, 0, true);
    }

    @Test
    void normalizesVanillaAndCompatibilityUnleashSentinels() {
        assertEquals(NO_LEASHER, PacketEventsEntityViewController.normalizeLeashHolderEntityID(0));
        assertEquals(NO_LEASHER, PacketEventsEntityViewController.normalizeLeashHolderEntityID(-1));
        assertEquals(1, PacketEventsEntityViewController.normalizeLeashHolderEntityID(1));
        assertEquals(-3, PacketEventsEntityViewController.normalizeLeashHolderEntityID(-3));
    }

}
