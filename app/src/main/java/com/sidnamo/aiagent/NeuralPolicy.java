package com.sidnamo.aiagent;

/**
 * Action-space constants shared by every lane. 1.0.13: the old 16x16 dense DQN that lived here was
 * replaced by {@link ConvPolicy} (64x64 input, file storage) in the screenshot/OCR lane as well;
 * old "game_v2_*" preference models are neither loaded nor deleted.
 */
final class NeuralPolicy {
    static final int ACTIONS=MarkerLayout.LIMIT+1;
    static final int ATTACK=5, SKILL=6, DODGE=7;
    static int mask(boolean[] allowed){int mask=0;for(int a=0;a<Math.min(ACTIONS,allowed.length);a++)if(allowed[a])mask|=1<<a;return mask;}
    private NeuralPolicy(){}
}
