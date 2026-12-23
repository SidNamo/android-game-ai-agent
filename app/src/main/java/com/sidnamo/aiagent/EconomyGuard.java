package com.sidnamo.aiagent;

import java.util.Locale;
import java.util.regex.Pattern;
import java.util.regex.Matcher;

/** Block actual billing and ad evidence, not the ordinary game's virtual economy. */
final class EconomyGuard {
    private static final Pattern HARD=Pattern.compile("(?i)\\b(?:ads?|advertisements?|advertising|watch (?:an? )?(?:ad|video)|rewarded (?:ad|video)|google\\s*play|play billing|billing|payment method|credit card|debit card|real money|in-app purchase|in app purchase|subscribe|subscription|usd|krw|eur|jpy|login|sign in)\\b|광고|동영상\\s*시청|영상\\s*시청|구글\\s*플레이|결제\\s*(?:수단|방법|정보|확인|하기|비밀번호)|현금\\s*결제|구독|로그인|₩|\\$|€|¥|\\d[\\d,]*\\s*원(?:\\s|$)");
    private static final Pattern FREE=Pattern.compile("(?i)^(?:claim free reward|collect free reward|free reward|claim reward|collect reward|receive reward|무료 보상 받기|무료 보상|보상 받기|보상 수령|보상받기)$");
    private static final String UNIT="coins?|gold|gems?|diamonds?|tokens?|credits?|코인|금화|골드|보석|다이아(?:몬드)?|토큰|크레딧";
    private static final String NUMBER="(?:\\d{1,7}|\\d{1,3}(?:,\\d{3}){1,2})";
    private static final Pattern COST=Pattern.compile("(?i)^(?:upgrade|buy|purchase|use|buy skill|buy item|learn skill|unlock skill|강화|구매|아이템 구매|사용|스킬 습득|스킬 구매|스킬 해금)\\s*[:：]?\\s*("+NUMBER+")\\s*("+UNIT+")$");
    private static final Pattern PRICE=Pattern.compile("(?im)^\\s*(?:price|cost|가격|비용|필요 재화)\\s*[:：]?\\s*("+NUMBER+")\\s*("+UNIT+")\\s*$");
    private static final Pattern BUY=Pattern.compile("(?i)^(?:buy|purchase|upgrade|buy skill|buy item|learn skill|unlock skill|confirm purchase|구매|아이템 구매|강화|스킬 습득|스킬 구매|스킬 해금|구매 확인)$");
    private static final Pattern ITEM=Pattern.compile("(?i)^(?:use owned item|use inventory item|보유 아이템 사용|인벤토리 아이템 사용)$");
    private static final Pattern BILLING_SCREEN=Pattern.compile("(?i)\\b(?:google\\s*play|play billing|billing|payment method|credit card|debit card|confirm payment|complete payment|payment password|subscription confirmation)\\b|구글\\s*플레이|결제\\s*(?:수단|방법|정보|확인|비밀번호)|현금\\s*결제");
    static boolean paymentScreen(String text){return text!=null&&BILLING_SCREEN.matcher(text).find();}
    static boolean monetizedId(String id){return id!=null&&id.toLowerCase(Locale.ROOT).matches(".*(?:play_billing|google_play|billing|watch_ad|rewarded_ad|real_money|payment_method).*");}
    static boolean billingPackage(String pkg){return pkg!=null&&(pkg.equals("com.android.vending")||pkg.equals("com.google.android.finsky"));}
    static boolean forbidden(String s){return s!=null&&HARD.matcher(s).find();}
    static boolean commerce(String s){return ScreenContext.classify(s)==ScreenContext.Kind.SHOP;}
    static boolean restrictedTarget(String s){return forbidden(s)||ScreenContext.restrictedTarget(s)||navigation(s,false)||navigation(s,true);}
    private static int number(String value){return Integer.parseInt(value.replace(",",""));}
    private static String aliases(String unit){
        return switch(unit.toLowerCase(Locale.ROOT)){
            case "coin","coins","코인" -> "coins?|코인";
            case "gold","금화","골드" -> "gold|금화|골드";
            case "gem","gems","보석" -> "gems?|보석";
            case "diamond","diamonds","다이아","다이아몬드" -> "diamonds?|다이아(?:몬드)?";
            case "token","tokens","토큰" -> "tokens?|토큰";
            default -> "credits?|크레딧";
        };
    }
    static boolean candidate(String label,String screen){
        if(label==null||screen==null||forbidden(label)||paymentScreen(screen))return false;
        String l=label.trim().replaceAll("\\s+"," ");
        if(FREE.matcher(l).matches()||ITEM.matcher(l).matches())return !forbidden(screen);
        Matcher cost=COST.matcher(l);
        int price;String unit;
        if(cost.matches()){price=number(cost.group(1));unit=cost.group(2);}
        else if(BUY.matcher(l).matches()&&!forbidden(screen)){
            Matcher p=PRICE.matcher(screen);
            if(!p.find())return false;
            price=number(p.group(1));unit=p.group(2);
            while(p.find())if(price!=number(p.group(1))||!aliases(unit).equals(aliases(p.group(2))))return false;
        }else return false;
        if(price<=0)return false;
        Matcher balance=Pattern.compile("(?im)^\\s*(?:balance\\s+|owned\\s+|보유\\s*)?(?:"+aliases(unit)+")\\s*[:：]?\\s*("+NUMBER+")\\s*$").matcher(screen);
        if(!balance.find())return false;
        int owned=number(balance.group(1));
        while(balance.find())if(number(balance.group(1))!=owned)return false;
        return owned>=price;
    }
    static boolean navigation(String label,boolean terminal){
        if(label==null||forbidden(label))return false;
        String l=label.trim().replaceAll("\\s+"," ").toLowerCase(Locale.ROOT);
        return terminal?l.matches("retry|restart|try again|play again|다시 시작|다시하기|재시작|재도전"):
            l.matches("start game|tap to start|play now|게임 시작|시작하기|터치하여 시작|터치해서 시작");
    }
    static boolean rawAllowed(String text){
        return !forbidden(text)&&!ScreenContext.modal(text)&&!RewardModel.read(text).blocked();
    }
    private EconomyGuard(){}
}