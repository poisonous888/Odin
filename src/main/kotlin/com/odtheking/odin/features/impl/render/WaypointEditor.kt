package com.odtheking.odin.features.impl.render

import com.mojang.blaze3d.platform.InputConstants
import com.odtheking.odin.OdinMod
import com.odtheking.odin.clickgui.settings.impl.BooleanSetting
import com.odtheking.odin.clickgui.settings.impl.SelectorSetting
import com.odtheking.odin.events.InputEvent
import com.odtheking.odin.events.LevelEvent
import com.odtheking.odin.events.RenderExtractEvent
import com.odtheking.odin.events.core.on
import com.odtheking.odin.features.Module
import com.odtheking.odin.features.impl.dungeon.dungeonwaypoints.*
import com.odtheking.odin.features.impl.dungeon.dungeonwaypoints.DungeonWaypoints.DungeonWaypoint
import com.odtheking.odin.features.impl.dungeon.dungeonwaypoints.DungeonWaypoints.WaypointType
import com.odtheking.odin.features.impl.dungeon.dungeonwaypoints.DungeonWaypoints.color
import com.odtheking.odin.features.impl.dungeon.dungeonwaypoints.DungeonWaypoints.depthCheck
import com.odtheking.odin.features.impl.dungeon.dungeonwaypoints.DungeonWaypoints.filled
import com.odtheking.odin.features.impl.dungeon.dungeonwaypoints.DungeonWaypoints.waypointType
import com.odtheking.odin.features.impl.dungeon.map.tile.DungeonRoom
import com.odtheking.odin.features.impl.render.Etherwarp.getEtherwarpDistance
import com.odtheking.odin.features.impl.render.waypoints.Waypoint
import com.odtheking.odin.features.impl.render.waypoints.Waypoints
import com.odtheking.odin.utils.Color.Companion.withAlpha
import com.odtheking.odin.utils.devMessage
import com.odtheking.odin.utils.getBlockBounds
import com.odtheking.odin.utils.isEtherwarpItem
import com.odtheking.odin.utils.modMessage
import com.odtheking.odin.utils.render.BoxStyle
import com.odtheking.odin.utils.render.drawStyledBox
import com.odtheking.odin.utils.skyblock.LocationUtils
import com.odtheking.odin.utils.skyblock.dungeon.DungeonUtils
import kotlinx.coroutines.launch
import net.minecraft.core.BlockPos
import net.minecraft.world.phys.AABB
import net.minecraft.world.phys.BlockHitResult
import net.minecraft.world.phys.HitResult

object WaypointEditor : Module(
    name = "Waypoint Editor",
    description = "Allows you to edit waypoints visually"
) {
    val allowTextEdit by BooleanSetting("Allow Text Edit", false, desc = "Allows you to set the text of a waypoint while sneaking.")
    
    private val editorHud by HUD("Editor HUD", "Shows information about the waypoint you're placing or looking at.", false) {
        drawWaypointEditorHud(it)
    }
    
    var lastEtherPos: BlockPos? = null
    var lastEtherTime = 0L
    
    init {
        on<LevelEvent.Load> {
            if(enabled)toggle()
            lastEtherPos = null
            lastEtherTime = 0L
        }
        
        on<RenderExtractEvent>{
            reachPosition?.takeIf {enabled}?.let {pos ->
                drawStyledBox(relativeAabbAt(pos).move(pos), color.withAlpha(0.3f), if(filled) BoxStyle.FILLED else BoxStyle.OUTLINE, depthCheck)
            }
        }
        
        on<InputEvent> {
            if(key.type != InputConstants.Type.MOUSE || mc.gui.screen() != null) return@on
            cacheEtherwarpTarget()
            if(DungeonUtils.inClear) handleDungeonWaypoint()
            else handleNormalWaypoint()
            
            if(mc.player?.isCrouching == true){
                key.value
            }
            else{
            
            }
        }
    }
    
    private val leftStand by SelectorSetting("Left Standing",ActionType.None,"")
    private val rightStand by SelectorSetting("Right Standing",ActionType.None,"")
    private val leftSneak by SelectorSetting("Left Sneaking",ActionType.None,"")
    private val rightSneak by SelectorSetting("Right Sneaking",ActionType.None,"")
    enum class ActionType{
        None,
        Add,
        Remove,
        Rename,
        Move,
        StopEditing,
    }
    fun handle(action:ActionType){
    
    }
    
    fun handleDungeonWaypoint() {
        val pos = reachPosition ?: return
        val room = DungeonUtils.currentRoom ?: return
        val blockPos = room.getRelativeCoords(pos)
        
        val hoveredWaypoint = room.waypoints.firstOrNull { it.blockPos == pos }
        val editableWaypoints = DungeonWaypoints.getEditableWaypoints(room)
        val editableWaypoint = editableWaypoints.firstOrNull { it.blockPos == blockPos }
        
        if (hoveredWaypoint != null && editableWaypoint == null) {
            modMessage("§eThat waypoint belongs to another active pack. Switch edit packs to change it.")
            return
        }
        if (allowTextEdit && mc.player?.isCrouching == true) {
            openWaypointTitlePrompt(room, blockPos, room.getRelativeAABB(relativeAabbAt(pos)), editableWaypoints)
            return
        }
        if (editableWaypoints.removeIf { it.blockPos == blockPos }) {
            devMessage("Removed waypoint at $blockPos")
            DungeonWaypoints.syncRoomToActive(room)
            OdinMod.scope.launch { DungeonWaypoints.saveWaypoints() }
            return
        }
        editableWaypoints.add(createDungeonWaypoint(blockPos, room.getRelativeAABB(relativeAabbAt(pos))))
        devMessage("Added waypoint at $blockPos")
    }
    
    fun handleNormalWaypoint() {
        val pos = reachPosition ?: return
        val island = LocationUtils.currentArea?: return
        
        val hoveredWaypoints = Waypoints.waypoints.filter{ it.blockPos == pos }
        
        if(allowTextEdit && mc.player?.isCrouching == true) {
            //openWaypointTitlePrompt(island, blockPos, island.getRelativeAABB(relativeAabbAt(pos)), editableWaypoints)
            return
        }
        if(hoveredWaypoints.isNotEmpty()) {
            devMessage("Removed waypoint at $pos")
            hoveredWaypoints.forEach{ Waypoints.remove(it) }
            //TODO save waypoints
            OdinMod.scope.launch {  }
            return
        }
        val new=Waypoint()
        Waypoints.submit(new,null)
        devMessage("Added waypoint at $pos")
    }
    
    fun addDungeonWaypoint(){
        
        DungeonWaypoints.syncRoomToActive(room)
        OdinMod.scope.launch { saveWaypoints() }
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
    
    private fun openWaypointTitlePrompt(
        room: DungeonRoom,
        blockPos: BlockPos,
        aabb: AABB,
        editableWaypoints: MutableList<DungeonWaypoint>,
    ) {
        OdinMod.mc.setScreenAndShow(TextPromptScreen("Waypoint Name").setCallback {text ->
            editableWaypoints.removeIf { it.blockPos == blockPos }
            editableWaypoints.add(createDungeonWaypoint(blockPos, aabb, text))
            devMessage("Added waypoint with $text at $blockPos")
            DungeonWaypoints.syncRoomToActive(room)
            OdinMod.mc.gui.setScreen(null)
            OdinMod.scope.launch { DungeonWaypoints.saveWaypoints() }
        })
    }
    
    private fun createDungeonWaypoint(blockPos: BlockPos,aabb: AABB,title: String? = null) = DungeonWaypoint(
        blockPos = blockPos,
        color = color.copy(),
        filled = filled,
        depth = depthCheck,
        aabb = aabb,
        title = title,
        type = waypointType.takeIf { it != WaypointType.NONE },
    )
    
    fun relativeAabbAt(pos: BlockPos): AABB =
        if (!useBlockSize) AABB(BlockPos.ZERO).inflate((sizeX - 1.0) / 2.0, (sizeY - 1.0) / 2.0, (sizeZ - 1.0) / 2.0)
        else pos.getBlockBounds() ?: AABB(BlockPos.ZERO)
    
    val reachPosition: BlockPos?
    get() {
        val hitResult = mc.hitResult
        return when {
            hitResult?.type == HitResult.Type.MISS -> Etherwarp.getEtherPos(mc.player?.position(), 5.0, returnEnd = true).pos
            hitResult is BlockHitResult-> hitResult.blockPos
            else -> null
        }
    }
    
    override fun onEnable() {
        super.onEnable()
        modMessage("Waypoint editing §aenabled§r!")
    }
    override fun onDisable() {
        super.onDisable()
        modMessage("Waypoint editing §cdisabled§r!")
    }
}