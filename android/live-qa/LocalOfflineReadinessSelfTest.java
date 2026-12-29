package es.codeoverdose.gym;

/** Deterministic checks against the same helper used by instrumentation. */
public final class LocalOfflineReadinessSelfTest {
    private static int checks;
    private static void require(boolean value) {
        if (!value) throw new AssertionError("Local readiness self-test failed");
        checks++;
    }
    private static void rejects(Runnable action) {
        try { action.run(); } catch (IllegalStateException expected) { checks++; return; }
        throw new AssertionError("Local readiness must fail closed");
    }
    private static boolean sample(LocalOfflineReadiness state, long time,
                                  boolean airplane, boolean wifi, boolean absent) {
        state.checkBeforeRead(time);
        return state.observe(time, time, airplane, wifi, absent);
    }
    public static void main(String[] args) {
        String first = "Wifi is disabled\n";
        String scan = "Wifi scanning is always available\n";
        String marker = "GYM_WIFI_STATUS_OK\n";
        String valid = first+scan+marker;
        require(LocalOfflineReadiness.wifiDisabled(valid));
        require(LocalOfflineReadiness.wifiDisabled(valid.replace("\n","\r\n")));
        require(LocalOfflineReadiness.wifiDisabled(first+"Wifi scanning is only available when wifi is enabled\n"+marker));
        for (String bad : new String[]{null, "", "Wifi is enabled\n"+scan+marker,
                " "+valid, valid.replace("disabled\n","disabled \n"), valid.replace("\n","\r"),
                "unknown\n"+valid, first+scan, first+scan+"GYM_WIFI_STATUS_OK", first+marker,
                first+scan+"GYM_WIFI_STATUS_OKGYM_WIFI_STATUS_OK\n", valid+marker,
                first+marker+scan+marker, first+scan+"GYM_WIFI_STATUS_O\n", valid+"\n",
                "Wifi is disabled"+scan+marker, first+"Wifi scanning is unknown\n"+marker,
                first+scan+"ERROR: failed\n"+marker, first+scan+"Wifi is enabled\n"+marker,
                first+"ERROR: failed\n"+marker, first+scan+"GYM_WIFI_STATUS_EXIT=1\n"}) {
            require(!LocalOfflineReadiness.wifiDisabled(bad));
        }
        LocalOfflineReadiness ready = new LocalOfflineReadiness(0L);
        require(!sample(ready,0L,true,true,true));
        require(!sample(ready,499L,true,true,true));
        require(sample(ready,500L,true,true,true));
        for(int clause=0;clause<3;clause++) {
            LocalOfflineReadiness flapped = new LocalOfflineReadiness(0L);
            require(!sample(flapped,0L,true,true,true));
            require(!sample(flapped,450L,clause!=0,clause!=1,clause!=2));
            require(!sample(flapped,500L,true,true,true));
            require(!sample(flapped,999L,true,true,true));
            require(sample(flapped,1000L,true,true,true));
        }
        LocalOfflineReadiness slow = new LocalOfflineReadiness(0L);
        require(!slow.observe(0L,100L,true,true,true));
        require(!slow.observe(500L,599L,true,true,true));
        require(slow.observe(600L,600L,true,true,true));
        LocalOfflineReadiness deadline = new LocalOfflineReadiness(0L);
        require(!sample(deadline,29_500L,true,true,true));
        require(!sample(deadline,29_999L,true,true,true));
        require(deadline.sleepMs(29_999L)==1L);
        require(deadline.remainingMs(29_999L)==1L);
        rejects(()->sample(deadline,30_000L,true,true,true));
        rejects(()->new LocalOfflineReadiness(0L).observe(29_999L,30_000L,true,true,true));
        rejects(()->new LocalOfflineReadiness(0L).checkBeforeRead(30_000L));
        rejects(()->new LocalOfflineReadiness(0L).sleepMs(30_000L));
        rejects(()->new LocalOfflineReadiness(0L).remainingMs(30_000L));
        LocalOfflineReadiness noReset = new LocalOfflineReadiness(0L);
        require(!sample(noReset,29_999L,false,false,false));
        rejects(()->sample(noReset,30_000L,false,false,false));
        LocalOfflineReadiness backwards = new LocalOfflineReadiness(10L);
        rejects(()->sample(backwards,9L,true,true,true));
        rejects(()->new LocalOfflineReadiness(0L).observe(100L,99L,true,true,true));
        rejects(()->new LocalOfflineReadiness(-1L));
        rejects(()->new LocalOfflineReadiness(Long.MAX_VALUE));
        require(new LocalOfflineReadiness(0L).sleepMs(0L)==100L);
        System.out.println("Local offline readiness self-test: "+checks+" checks passed");
    }
}
