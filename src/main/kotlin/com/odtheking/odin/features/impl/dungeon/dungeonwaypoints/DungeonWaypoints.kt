package com.odtheking.odin.features.impl.dungeon.dungeonwaypoints

import com.github.stivais.commodore.parsers.CommandParsable
import com.mojang.blaze3d.platform.InputConstants
import com.odtheking.odin.OdinMod
import com.odtheking.odin.OdinMod.scope
import com.odtheking.odin.clickgui.settings.RenderableSetting.Companion.withDependency
import com.odtheking.odin.clickgui.settings.impl.*
import com.odtheking.odin.events.*
import com.odtheking.odin.events.core.EventPriority
import com.odtheking.odin.events.core.on
import com.odtheking.odin.events.core.onReceive
import com.odtheking.odin.features.Module
import com.odtheking.odin.features.impl.render.Etherwarp
import com.odtheking.odin.features.impl.render.Etherwarp.getEtherwarpDistance
import com.odtheking.odin.features.impl.render.WaypointEditor
import com.odtheking.odin.utils.Color
import com.odtheking.odin.utils.Colors
import com.odtheking.odin.utils.center
import com.odtheking.odin.utils.isEtherwarpItem
import com.odtheking.odin.utils.modMessage
import com.odtheking.odin.utils.render.drawBoxes
import com.odtheking.odin.utils.render.drawText
import com.odtheking.odin.utils.skyblock.dungeon.DungeonUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import net.minecraft.core.BlockPos
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket
import net.minecraft.world.phys.AABB

/**
 * Custom Waypoints for Dungeons
 * @author Bonsai
 */
object DungeonWaypoints : Module(
    name = "Dungeon Waypoints",
    description = "Custom Waypoints for Dungeon Rooms."
) {
    val titleScale by NumberSetting("Title Scale", 1f, 0.1..4.0, increment = 0.1f, desc = "The scale of the titles of waypoints.")
    val disableDepth by BooleanSetting("Global Depth", false, desc = "Disables depth testing for all waypoints.")

    var selectedPackIds by ListSetting("Selected Waypoint Packs", mutableListOf<String>())
    var editPackId by StringSetting("Edit Waypoint Pack", "", length = 256, desc = "", placeholder = "").hide()
    var loadedPacks: MutableMap<String, MutableMap<String, MutableList<DungeonWaypoint>>> = mutableMapOf()
    var allActiveWaypoints: MutableMap<String, MutableList<DungeonWaypoint>> = mutableMapOf()

    private val resetButton by ActionSetting("Reset Current Room", desc = "Resets the waypoints for the current room.") {
        val room = DungeonUtils.currentRoom ?: return@ActionSetting modMessage("§cRoom not found!")
        val waypoints = getEditableWaypoints(room)
        if (waypoints.isEmpty()) return@ActionSetting modMessage("§cCurrent room does not have any editable waypoints!")
        waypoints.clear()
        syncRoomToActive(room)
        scope.launch { saveWaypoints() }
        modMessage("§aSuccessfully reset current room!")
    }
    
    private val openManager by ActionSetting("Open Waypoint Manager", desc = "Opens the waypoint manager") {
        mc.setScreenAndShow(WaypointPackSelectorScreen(null))
    }
    
    var lastEtherPos: BlockPos? = null
    var lastEtherTime = 0L

    init {
        onReceive<ClientboundPlayerPositionPacket> {
            SecretWaypoints.onEtherwarp(this)
        }

        on<SecretPickupEvent.Bat> {
            SecretWaypoints.onSecret(this)
        }

        on<SecretPickupEvent.Item> {
            SecretWaypoints.onSecret(this)
        }

        on<SecretPickupEvent.Interact> {
            SecretWaypoints.onSecret(this)
        }

        on<RoomEnterEvent> {
            room?.setWaypoints()
        }

        on<LevelEvent.Load> {
            scope.launch(Dispatchers.IO) { loadWaypoints() }
            resetClickedWaypoints()
            lastEtherPos = null
            lastEtherTime = 0L
        }

        on<RenderExtractEvent> (EventPriority.HIGHEST) {
            renderWaypoints(this)
        }
        
        on<InputEvent> {
            cacheEtherwarpTarget()
        }
    }
    
    fun renderWaypoints(event: RenderExtractEvent) {
        if (!DungeonUtils.inClear) return
        val room = DungeonUtils.currentRoom ?: return
        event.drawBoxes(room.waypoints, disableDepth)
        room.waypoints.forEach { waypoint ->
            if (waypoint.isClicked || waypoint.title == null) return@forEach
            event.drawText(
                waypoint.title, waypoint.blockPos.center.add(0.0, 0.1 * titleScale, 0.0),
                titleScale, waypoint.depth
            )
        }
    }
    
    private fun cacheEtherwarpTarget() {
        OdinMod.mc.player?.mainHandItem?.isEtherwarpItem()?.let {item ->
            Etherwarp.getEtherPos(OdinMod.mc.player?.position(), getEtherwarpDistance(item))
                .takeIf { it.succeeded && it.pos != null }
                ?.also {
                    lastEtherTime = System.currentTimeMillis()
                    lastEtherPos = it.pos
                }
        }
    }

    @CommandParsable
    enum class WaypointType {
        NONE, NORMAL, SECRET, ETHERWARP
    }

    data class DungeonWaypoint(
        val blockPos: BlockPos, val color: Color, val filled: Boolean,
        val depth: Boolean, val aabb: AABB, val title: String? = null,
        var type: WaypointType? = null, @Transient var isClicked: Boolean = false,
    ) {
        inline val isSecret: Boolean get() = type == WaypointType.SECRET
    }

    override fun onKeybind() {
        WaypointEditor.toggle()
        modMessage("Waypoint editing has been moved to its own module, you can bind the key there")
    }
}