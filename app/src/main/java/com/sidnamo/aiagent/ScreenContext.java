package com.sidnamo.aiagent;

import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/** Distinguish a screen from a navigation label. Duplicated OCR/accessibility text is not corroboration. */
final class ScreenContext {
    enum Kind { PLAY, SHOP, INVENTORY, MENU }
    private static Set<String> lines(String text){
        Set<String> out=new HashSet<>();
        if(text!=null)for(String raw:text.split("\\R")){
            String line=raw.trim().replaceAll("\\s+"," ").toLowerCase(Locale.ROOT);
            if(!line.isEmpty())out.add(line);
        }
        return out;
    }
    private static boolean has(Set<String> lines,String pattern){
        for(String line:lines)if(line.matches(pattern))return true;
        return false;
    }
    private static final String SHOP="shop|store|item shop|skill shop|상점|아이템 상점|스킬 상점";
    private static final String INVENTORY="inventory|equipment|equipment comparison|인벤토리|장비|장비 비교|장비창";
    private static final String PRICE="(?:price|cost|가격|비용|필요 재화)\\s*[:：]?\\s*\\d[\\d,]*.*";
    private static final String BUY="(?:buy|purchase|upgrade|buy item|buy skill|learn skill|unlock skill|구매|강화|아이템 구매|스킬 구매|스킬 습득)(?:\\s*[:：]?\\s*\\d[\\d,]*\\s+.+)?";
    private static final String EQUIP="equip|equip selected item|sell|sell selected item|장착|선택 아이템 장착|판매|선택 아이템 판매";
    private static final String STAT="(?:attack|defense|health|hp|speed|critical|crit|공격력|방어력|체력|이동\\s*속도|치명타)\\s*[:：]\\s*\\d[\\d,]*%?";
    private static final String SLOT="(?:slot|부위)\\s*[:：]\\s*.+";
    private static final String CURRENT="equipped item|currently equipped|current equipment|현재 장착|장착 중인 아이템|현재 장비";
    private static final String SELECTED="selected item|candidate item|비교 아이템|선택 아이템|선택한 아이템";
    private static final String CLOSE="close|cancel|닫기|취소|back to game|return to game|게임으로 돌아가기";
    private static final String RESUME="resume game|resume|continue game|게임 재개|계속하기";
    static Kind classify(String text){
        Set<String> l=lines(text);
        boolean close=has(l,CLOSE), stat=has(l,STAT),slot=has(l,SLOT);
        boolean comparison=has(l,CURRENT)&&has(l,SELECTED)&&(stat||slot);
        boolean inventory=has(l,INVENTORY)&&has(l,EQUIP)&&(stat||slot||close);
        if(comparison||inventory)return Kind.INVENTORY;
        boolean price=has(l,PRICE), buy=has(l,BUY);
        if((has(l,SHOP)&&(price||buy&&close))||(price&&buy))return Kind.SHOP;
        if(has(l,"paused|pause menu|settings|일시정지됨|일시정지 메뉴|설정")&&(close||has(l,RESUME)))return Kind.MENU;
        return Kind.PLAY;
    }
    static boolean modal(String text){return classify(text)!=Kind.PLAY;}
    /** A suspicious target is not permission to block the whole game. */
    static boolean restrictedTarget(String label){
        return has(lines(label),SHOP+"|"+INVENTORY+"|"+BUY+"|"+EQUIP+"|"+CLOSE+"|"+RESUME+
            "|menu|settings|pause|main menu|confirm|checkout|payment|claim reward|free reward|collect reward|메뉴|설정|일시정지|확인|결제|보상 받기|보상받기|보상 수령");
    }
    static boolean exitLabel(String label,Kind kind){
        Set<String> l=lines(label);
        return kind!=Kind.PLAY&&l.size()==1&&(has(l,CLOSE)||(kind==Kind.MENU&&has(l,RESUME)));
    }
    private ScreenContext(){}
}