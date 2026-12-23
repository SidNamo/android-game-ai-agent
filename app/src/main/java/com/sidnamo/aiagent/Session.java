package com.sidnamo.aiagent;

/** Process-local opt-in session. Never resumes across process death. */
final class Session {
    static String target="";
    static boolean pilot=false;
    static boolean paused=false;
    static long epoch=0;
    /** Latest status message (read-only outside; write through {@link #status(String)}). */
    static String status="중지됨";
    /** Screenshot-lane diagnostics shown only on the main screen, below the board. */
    static String detail="";
    static boolean connected=false;
    /** 1.0.14 fixed-item board shared by the overlay and the main screen. */
    static final StatusBoard board=new StatusBoard();

    /** Every status message goes through here: steady states fill the 상태 row, momentary ones become events. */
    static void status(String s){
        status=s==null?"":s;
        board.post(status,System.currentTimeMillis());
    }
    static void start(String pkg, boolean auto) {
        epoch++; target=pkg; pilot=auto; paused=false; detail=""; board.reset(); status("게임 화면 대기 중");
    }
    static void stop() {
        epoch++; target=""; pilot=false; paused=false; detail=""; status("중지됨");
    }
    static void togglePause(){
        if(target.isEmpty())return;
        paused=!paused;status(paused?"AI 일시정지 · 학습과 조작 중단":"AI 재개 대기");
    }
    static void observeOnly(String reason) {
        epoch++; pilot=false; paused=false; status(reason);
    }
    private Session() {}
}
