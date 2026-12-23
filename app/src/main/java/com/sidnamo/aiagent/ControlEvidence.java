package com.sidnamo.aiagent;

import java.util.Locale;

/** Strict resource-ID fallback for unlabelled, exposed controls, not blind icon taps. */
final class ControlEvidence {
    static int action(String id,String pkg){
        String name=name(id,pkg);
        return switch(name){
            case "btn_move_up","btn_move_forward","button_jump","btn_jump","control_up","btn_accelerate" -> QTable.FORWARD;
            case "btn_move_left","button_move_left","control_left","btn_steer_left" -> QTable.LEFT;
            case "btn_move_right","button_move_right","control_right","btn_steer_right" -> QTable.RIGHT;
            case "btn_move_down","btn_move_backward","control_down","btn_brake" -> QTable.BACK;
            case "btn_attack","button_attack","control_attack" -> NeuralPolicy.ATTACK;
            case "btn_skill","button_skill","control_skill" -> NeuralPolicy.SKILL;
            case "btn_dodge","button_dodge","control_dodge" -> NeuralPolicy.DODGE;
            default -> -1;
        };
    }
    static boolean joystick(String id,String pkg){
        return switch(name(id,pkg)){
            case "movement_joystick","move_joystick","joystick_move","control_joystick" -> true;
            default -> false;
        };
    }
    static String name(String id,String pkg){
        if(id==null||pkg==null||!id.startsWith(pkg+":id/"))return "";
        return id.substring(pkg.length()+4).toLowerCase(Locale.ROOT);
    }
    private ControlEvidence(){}
}