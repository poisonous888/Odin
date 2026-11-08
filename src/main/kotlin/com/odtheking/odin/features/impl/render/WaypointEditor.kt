package com.odtheking.odin.features.impl.render

import com.mojang.blaze3d.platform.InputConstants
import com.odtheking.odin.OdinMod
import com.odtheking.odin.clickgui.settings.RenderableSetting.Companion.withDependency
import com.odtheking.odin.clickgui.settings.impl.BooleanSetting
import com.odtheking.odin.clickgui.settings.impl.DropdownSetting
import com.odtheking.odin.clickgui.settings.impl.NumberSetting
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
import com.odtheking.odin.features.impl.render.waypoints.Waypoint
import com.odtheking.odin.features.impl.render.waypoints.Waypoints
import com.odtheking.odin.utils.Color.Companion.withAlpha
import com.odtheking.odin.utils.devMessage
import com.odtheking.odin.utils.getBlockBounds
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

object WaypointEditor:Module(
    name="Waypoint Editor",description="Allows you to edit waypoints visually"
) {
    val allowTextEdit by BooleanSetting("Allow Text Edit",false,desc="Allows you to set the text of a waypoint while sneaking.")
    private val reachDistance by NumberSetting("Reach Distance",5.0,0..10,0.1,"Controls how far away waypoint interactions are")
    private val editorHud by HUD("Editor HUD","Shows information about the waypoint you're placing or looking at.",false) {
        drawWaypointEditorHud(it)
    }
    
    init {
        on<LevelEvent.Load> {
            if(enabled) toggle()
        }
        
        on<RenderExtractEvent> {
            reachPosition?.takeIf {enabled}?.let {pos ->
                drawStyledBox(relativeAabbAt(pos,true,.0,.0,.0).move(pos),color.withAlpha(0.3f),if(filled) BoxStyle.FILLED else BoxStyle.OUTLINE,depthCheck)
            }
        }
        
        on<InputEvent> {
            if(key.type!=InputConstants.Type.MOUSE||mc.gui.screen()!=null) return@on
            if(DungeonUtils.inClear) addRemoveDungeon()
            else addRemoveNormal()
            
            val crouching=mc.player?.isCrouching==true
            val right=key.value==InputConstants.MOUSE_BUTTON_RIGHT
            val action=when {
                !right&&!crouching->leftStand
                right&&!crouching->rightStand
                !right&&crouching->leftSneak
                else->rightSneak
            }
            handle(action)
        }
    }
    
    private val actionsCat by DropdownSetting("Click Actions",desc="")
    private val leftStand by SelectorSetting("Left Standing",ActionType.None,"").withDependency {actionsCat}
    private val rightStand by SelectorSetting("Right Standing",ActionType.None,"").withDependency {actionsCat}
    private val leftSneak by SelectorSetting("Left Sneaking",ActionType.None,"").withDependency {actionsCat}
    private val rightSneak by SelectorSetting("Right Sneaking",ActionType.None,"").withDependency {actionsCat}
    
    enum class ActionType {
        None,
        AddRemove,
        StartArea,
        Rename,
        Move,
        StopEditing,
    }
    
    fun handle(action:ActionType) {
        val inDungeons=DungeonUtils.inClear
        when(action) {
            ActionType.StopEditing->if(enabled) toggle()
            ActionType.None-> {}
            ActionType.AddRemove-> {
                if(inDungeons) addRemoveDungeon()
                else addRemoveNormal()
            }
            
            else->TODO()
        }
    }
    
    private fun addRemoveDungeon() {
        val pos=reachPosition?:return
        val room=DungeonUtils.currentRoom?:return
        val blockPos=room.getRelativeCoords(pos)
        
        val hoveredWaypoint=room.waypoints.firstOrNull {it.blockPos==pos}
        val editableWaypoints=DungeonWaypoints.getEditableWaypoints(room)
        val editableWaypoint=editableWaypoints.firstOrNull {it.blockPos==blockPos}
        
        if(hoveredWaypoint!=null&&editableWaypoint==null) {
            modMessage("§eThat waypoint belongs to another active pack. Switch edit packs to change it.")
            return
        }
        if(editableWaypoints.removeIf {it.blockPos==blockPos}) {
            devMessage("Removed waypoint at $blockPos")
            DungeonWaypoints.syncRoomToActive(room)
            OdinMod.scope.launch {DungeonWaypoints.saveWaypoints()}
            return
        }
        editableWaypoints.add(createDungeonWaypoint(blockPos,room.getRelativeAABB(relativeAabbAt(pos,true,1.0,1.0,1.0))))
        devMessage("Added waypoint at $blockPos")
    }
    
    private fun addRemoveNormal() {
        val pos=reachPosition?:return
        val island=LocationUtils.currentArea.name
        
        val activeWaypoints=Waypoints.waypoints.filter{it.area==island}
        val hoveredWaypoints=Waypoints.waypoints.filter{it.blockPos==pos}
        
        if(allowTextEdit&&mc.player?.isCrouching==true) {
            //openWaypointTitlePrompt(island, blockPos, island.getRelativeAABB(relativeAabbAt(pos)), editableWaypoints)
            return
        }
        if(hoveredWaypoints.isNotEmpty()) {
            devMessage("Removed waypoint at $pos")
            hoveredWaypoints.forEach {Waypoints.remove(it)}
            //TODO save waypoints
            OdinMod.scope.launch { }
            return
        }
        val new=Waypoint()
        Waypoints.submit(new,null)
        devMessage("Added waypoint at $pos")
    }
    
    private fun renameDungeon(){
        val pos=reachPosition?:return
        val room=DungeonUtils.currentRoom?:return
        val blockPos=room.getRelativeCoords(pos)
        
        val editableWaypoints=DungeonWaypoints.getEditableWaypoints(room)
        
        renameScreen{
            val aabb=room.getRelativeAABB(relativeAabbAt(pos,true,.0,.0,.0))
            editableWaypoints.removeIf {it.blockPos==blockPos}
            editableWaypoints.add(createDungeonWaypoint(blockPos,aabb,this))
            devMessage("Added waypoint with $this at $blockPos")
            DungeonWaypoints.syncRoomToActive(room)
            OdinMod.mc.gui.setScreen(null)
            OdinMod.scope.launch {DungeonWaypoints.saveWaypoints()}
        }
    }
    
    private fun renameScreen(apply:String.()->Unit) {
        OdinMod.mc.setScreenAndShow(TextPromptScreen("Waypoint Name").setCallback {apply(it)})
    }
    
    private fun createDungeonWaypoint(blockPos:BlockPos,aabb:AABB,title:String?=null)=DungeonWaypoint(
        blockPos=blockPos,
        color=color.copy(),
        filled=filled,
        depth=depthCheck,
        aabb=aabb,
        title=title,
        type=waypointType.takeIf {it!=WaypointType.NONE},
    )
    
    fun relativeAabbAt(pos:BlockPos,useBlockSize:Boolean,sizeX:Double,sizeY:Double,sizeZ:Double):AABB=
        if(!useBlockSize)AABB(BlockPos.ZERO).inflate((sizeX-1.0)/2.0,(sizeY-1.0)/2.0,(sizeZ-1.0)/2.0)
        else pos.getBlockBounds()?:AABB(BlockPos.ZERO)
    
    val reachPosition:BlockPos?
        get() {
            val hitResult=mc.hitResult
            return when {
                hitResult?.type==HitResult.Type.MISS->Etherwarp.getEtherPos(mc.player?.position(),reachDistance,returnEnd=true).pos
                hitResult is BlockHitResult->hitResult.blockPos
                else->null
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