package com.sidnamo.aiagent;

import android.view.accessibility.AccessibilityWindowInfo;
import java.util.List;

/** Pure window-selection rule for the target game, kept free of Android objects so it can be unit tested. */
final class WindowChoice {
    static final int NONE=-1;
    /** One default-display window. owner is "" when unknown; null when it was not read. */
    record View(int id,int type,boolean active,String owner){}

    /**
     * Returns the id of the target game's window, or NONE.
     * Normally exactly one active/focused application window must belong to pkg.
     * While our marker editor owns the interaction, the original game window is kept only if
     * no billing window exists and every active/focused window is the game or our own overlay.
     */
    static int game(List<View> windows,String pkg,String self,boolean editing,int editorWindow,boolean overOwnOverlay){
        int candidate=NONE;
        for(var w:windows)if(w.type()==AccessibilityWindowInfo.TYPE_APPLICATION&&w.active()){
            if(!pkg.equals(w.owner())||candidate!=NONE)return NONE;
            candidate=w.id();
        }
        if(candidate!=NONE||!editing)return candidate;
        boolean own=overOwnOverlay;int original=NONE;
        for(var w:windows){
            if(EconomyGuard.billingPackage(w.owner()))return NONE;
            if(w.active()){
                if(w.type()==AccessibilityWindowInfo.TYPE_ACCESSIBILITY_OVERLAY&&self.equals(w.owner()))own=true;
                else if(!pkg.equals(w.owner()))return NONE;
            }
            if(w.id()==editorWindow&&w.type()==AccessibilityWindowInfo.TYPE_APPLICATION&&pkg.equals(w.owner()))original=w.id();
        }
        return own?original:NONE;
    }
    private WindowChoice(){}
}
