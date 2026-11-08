package com.odtheking.odin.features.impl.render

import com.mojang.blaze3d.platform.InputConstants
import com.odtheking.odin.OdinMod
import com.odtheking.odin.clickgui.settings.RenderableSetting.Companion.withDependency
import com.odtheking.odin.clickgui.settings.impl.BooleanSetting
import com.odtheking.odin.clickgui.settings.impl.ColorSetting
import com.odtheking.odin.clickgui.settings.impl.DropdownSetting
import com.odtheking.odin.clickgui.settings.impl.KeybindSetting
import com.odtheking.odin.clickgui.settings.impl.NumberSetting
import com.odtheking.odin.clickgui.settings.impl.SelectorSetting
import com.odtheking.odin.clickgui.settings.impl.label
import com.odtheking.odin.events.InputEvent
import com.odtheking.odin.events.LevelEvent
import com.odtheking.odin.events.RenderExtractEvent
import com.odtheking.odin.events.core.on
import com.odtheking.odin.features.Module
import com.odtheking.odin.features.ModuleManager
import com.odtheking.odin.features.impl.dungeon.dungeonwaypoints.*
import com.odtheking.odin.features.impl.dungeon.dungeonwaypoints.DungeonWaypoints.DungeonWaypoint
import com.odtheking.odin.features.impl.dungeon.dungeonwaypoints.DungeonWaypoints.WaypointType
import com.odtheking.odin.features.impl.dungeon.map.tile.DungeonRoom
import com.odtheking.odin.features.impl.render.waypoints.Trigger
import com.odtheking.odin.features.impl.render.waypoints.Waypoint
import com.odtheking.odin.features.impl.render.waypoints.Waypoints
import com.odtheking.odin.utils.Color.Companion.withAlpha
import com.odtheking.odin.utils.Colors
import com.odtheking.odin.utils.devMessage
import com.odtheking.odin.utils.getBlockBounds
import com.odtheking.odin.utils.modMessage
import com.odtheking.odin.utils.render.BoxStyle
import com.odtheking.odin.utils.render.drawStyledBox
import com.odtheking.odin.utils.skyblock.KuudraUtils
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
    private val reachDistance by NumberSetting("Edit Distance",5.0,0..10,0.1,"Controls how far away waypoint interactions are")
    
    var waypointType by SelectorSetting("Waypoint Type", WaypointType.NONE, desc = "The type of waypoint you want to place.")
    var color by ColorSetting("Color", Colors.MINECRAFT_GREEN, true, desc = "The color of the next waypoint you place.")
    var filled by BooleanSetting("Filled", false, desc = "If the next waypoint you place should be 'filled'.")
    var depthCheck by BooleanSetting("Depth check", false, desc = "Whether the next waypoint you place should have a depth check.")
//    var useBlockSize by BooleanSetting("Use block size", true, desc = "Use the size of the block you click for waypoint size.")
//    var sizeX by NumberSetting("Size X", 1.0, .1..5.0, 0.01, desc = "The X size of the next waypoint you place.").withDependency { !useBlockSize && settingsDropDown }
//    var sizeY by NumberSetting("Size Y", 1.0, .1..5.0, 0.01, desc = "The Y size of the next waypoint you place.").withDependency { !useBlockSize && settingsDropDown }
//    var sizeZ by NumberSetting("Size Z", 1.0, .1..5.0, 0.01, desc = "The Z size of the next waypoint you place.").withDependency { !useBlockSize && settingsDropDown }
    
    
    
    
    
    private val editModeSettings by DropdownSetting("Edit Mode Settings", desc = "Shows color settings for the cyclable edit-mode presets.")
    private var presetNone by ColorSetting("None Color", Colors.MINECRAFT_GREEN, true, "Color for \"None\" Waypoints").withDependency { editModeSettings }
    private var presetNormal by ColorSetting("Normal Color", Colors.MINECRAFT_RED, true, "Color for Normal Waypoints").withDependency { editModeSettings }
    private var presetSecret by ColorSetting("Secret Color", Colors.MINECRAFT_BLUE, true, "Color for cyclable preset 3.").withDependency { editModeSettings }
    private var presetEtherwarp by ColorSetting("Etherwarp Color", Colors.MINECRAFT_GOLD, true, "Color for cyclable preset 4.").withDependency { editModeSettings }
    private var cycleWaypointType by KeybindSetting("Cycle Waypoint", InputConstants.UNKNOWN, "Keybind to cycle the waypoint type.").withDependency { editModeSettings }
        .onPress {
            waypointType = WaypointType.entries[(waypointType.ordinal + 1) % WaypointType.entries.size]
            color = when (waypointType) {
                WaypointType.NONE -> presetNone
                WaypointType.NORMAL -> presetNormal
                WaypointType.SECRET -> presetSecret
                WaypointType.ETHERWARP -> presetEtherwarp
            }
            modMessage("§aWaypoint type changed to §c${waypointType.label}§a.")
        }
    
    
    
    private val editorHud by HUD("Editor HUD","Shows information about the waypoint you're placing or looking at.",false) {
        drawWaypointEditorHud(it)
    }
    
    init {
        on<LevelEvent.Load>{
            if(enabled) toggle()
        }
        
        on<RenderExtractEvent>{
            reachPosition?.takeIf{enabled}?.let {pos ->
                drawStyledBox(relativeAabbAt(pos,true,.0,.0,.0).move(pos),color.withAlpha(0.3f),if(filled) BoxStyle.FILLED else BoxStyle.OUTLINE,depthCheck)
            }
        }
        
        on<InputEvent> {
            if(key.type!=InputConstants.Type.MOUSE||mc.gui.screen()!=null)return@on
            val crouching=mc.player?.isCrouching==true
            val right=key.value==InputConstants.MOUSE_BUTTON_RIGHT
            val action=when{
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
        AddArea,
        Rename,
        Move,
        StopEditing,
    }
    
    fun handle(action:ActionType) {
        val pos=reachPosition?:return
        if(DungeonUtils.inClear){
            val room=DungeonUtils.currentRoom?:return
            when(action) {
                ActionType.StopEditing->if(enabled)toggle()
                ActionType.None->{}
                ActionType.AddRemove->{
                    addRemoveDungeon(pos,room)
                }
                else->TODO()
            }
        }
        else{
            val island=if(DungeonUtils.inDungeons)
                DungeonUtils.getF7Phase().name
            else if(KuudraUtils.inKuudra)
                ""+KuudraUtils.phase
            else LocationUtils.currentArea.name
            
            when(action) {
                ActionType.StopEditing->if(enabled)toggle()
                ActionType.None->{}
                ActionType.AddRemove->{
                    addRemoveNormal(pos, island)
                }
                else->TODO()
            }
        }
    }
    
    private fun addRemoveDungeon(pos:BlockPos,room:DungeonRoom) {
        val blockPos=room.getRelativeCoords(pos)
        
        val hoveredWaypoint=room.waypoints.firstOrNull {it.blockPos==pos}
        val editableWaypoints=DungeonWaypoints.getEditableWaypoints(room)
        val editableWaypoint=editableWaypoints.firstOrNull {it.blockPos==blockPos}
        
        if(hoveredWaypoint!=null&&editableWaypoint==null) {
            modMessage("§eThat waypoint belongs to another active pack. Switch edit packs to change it.")
            return
        }
        if(editableWaypoints.removeIf{it.blockPos==blockPos}){
            devMessage("Removed dungeon waypoint at $blockPos")
            DungeonWaypoints.syncRoomToActive(room)
            return
        }
        editableWaypoints.add(getNewDungeon(blockPos,room.getRelativeAABB(relativeAabbAt(pos,true,1.0,1.0,1.0))))
        devMessage("Added dungeon waypoint at $blockPos")
    }
    
    private fun addRemoveNormal(pos:BlockPos,island:String) {
        val activeWaypoints=Waypoints.waypoints.filter{it.area==island}
        val hoveredWaypoints=Waypoints.waypoints.filter{it.blockPos==pos}
        
        if(hoveredWaypoints.isNotEmpty()) {
            devMessage("Removed waypoint at $pos")
            hoveredWaypoints.forEach {Waypoints.remove(it)}
            return
        }
        val new=Waypoint()
        Waypoints.submit(new,null)
        devMessage("Added waypoint at $pos")
    }
    
    private fun renameDungeon(pos:BlockPos,room:DungeonRoom){
        val blockPos=room.getRelativeCoords(pos)
        val editableWaypoints=DungeonWaypoints.getEditableWaypoints(room)
        renameScreen{
            val aabb=room.getRelativeAABB(relativeAabbAt(pos,true,.0,.0,.0))
            editableWaypoints.removeIf {it.blockPos==blockPos}
            editableWaypoints.add(getNewDungeon(blockPos,aabb,this))
            devMessage("Added waypoint with $this at $blockPos")
            DungeonWaypoints.syncRoomToActive(room)
            OdinMod.mc.gui.setScreen(null)
        }
    }
    
    private fun renameNormal(pos:BlockPos){
        val room=DungeonUtils.currentRoom?:return
        val blockPos=room.getRelativeCoords(pos)
        
        val editableWaypoints=DungeonWaypoints.getEditableWaypoints(room)
        
        renameScreen{
            val aabb=room.getRelativeAABB(relativeAabbAt(pos,true,.0,.0,.0))
            editableWaypoints.removeIf {it.blockPos==blockPos}
            editableWaypoints.add(getNewDungeon(blockPos,aabb,this))
            devMessage("Added waypoint with $this at $blockPos")
            DungeonWaypoints.syncRoomToActive(room)
            OdinMod.mc.gui.setScreen(null)
        }
    }
    
    private fun renameScreen(apply:String.()->Unit) {
        OdinMod.mc.setScreenAndShow(TextPromptScreen("Waypoint Name").setCallback {apply(it)})
    }
    
    private fun getNewDungeon(blockPos:BlockPos,aabb:AABB,title:String?=null)=DungeonWaypoint(
        blockPos,
        color.copy(),
        filled,
        depthCheck,
        aabb,
        title,
        waypointType.takeIf{it!=WaypointType.NONE},
    )
    
    private fun getNewNormal(aabb:AABB,label:String="",command:String?=null,radius:Float?=null)=Waypoint(
        LocationUtils.currentArea.name,
        aabb.minPosition,
        aabb.maxPosition,
        label,
        color.copy(),
        Trigger.VISUAL,
        command,
        radius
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
        OdinMod.scope.launch{
            DungeonWaypoints.saveWaypoints()
            ModuleManager.saveConfigurations()
        }
    }
}