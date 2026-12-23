package com.sidnamo.aiagent;

/** Compound and diagonal actions are legal only when every required control is verified. */
final class CompoundAction {
    static final int ACCEL_LEFT=8, ACCEL_RIGHT=9, LEFT_ATTACK=10, RIGHT_ATTACK=11, FORWARD_ATTACK=12, BACK_ATTACK=13;
    static final int JOYSTICK_UP_LEFT=14, JOYSTICK_UP_RIGHT=15, JOYSTICK_DOWN_LEFT=16, JOYSTICK_DOWN_RIGHT=17;
    static final int COUNT=18;
    record Pair(int first,int second){}
    record Direction(float x,float y){}
    static Direction joystickDirection(int action){
        return switch(action){
            case QTable.FORWARD -> new Direction(0,-1);
            case QTable.BACK -> new Direction(0,1);
            case QTable.LEFT -> new Direction(-1,0);
            case QTable.RIGHT -> new Direction(1,0);
            case JOYSTICK_UP_LEFT -> new Direction(-1,-1);
            case JOYSTICK_UP_RIGHT -> new Direction(1,-1);
            case JOYSTICK_DOWN_LEFT -> new Direction(-1,1);
            case JOYSTICK_DOWN_RIGHT -> new Direction(1,1);
            default -> null;
        };
    }
    static Pair pair(int action){
        return switch(action){
            case ACCEL_LEFT -> new Pair(QTable.FORWARD,QTable.LEFT);
            case ACCEL_RIGHT -> new Pair(QTable.FORWARD,QTable.RIGHT);
            case LEFT_ATTACK -> new Pair(QTable.LEFT,NeuralPolicy.ATTACK);
            case RIGHT_ATTACK -> new Pair(QTable.RIGHT,NeuralPolicy.ATTACK);
            case FORWARD_ATTACK -> new Pair(QTable.FORWARD,NeuralPolicy.ATTACK);
            case BACK_ATTACK -> new Pair(QTable.BACK,NeuralPolicy.ATTACK);
            default -> null;
        };
    }
    static boolean joystickDiagonal(int action){
        return action>=JOYSTICK_UP_LEFT&&action<=JOYSTICK_DOWN_RIGHT;
    }
    static boolean eligible(int action,int coordinateMask,boolean racing,boolean joystick){
        if(joystickDiagonal(action))return joystick;
        Pair p=pair(action);
        if(p==null)return false;
        if(action<=ACCEL_RIGHT)return racing&&has(coordinateMask,p.first())&&has(coordinateMask,p.second());
        return joystick&&has(coordinateMask,p.second());
    }
    private static boolean has(int mask,int a){return (mask&(1<<a))!=0;}
    private CompoundAction(){}
}