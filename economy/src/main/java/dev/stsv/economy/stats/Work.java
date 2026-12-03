package dev.stsv.economy.stats;

/**
 * What an active minute was spent on (관리자 성적): the dominant kind of action in it. The order is the tie-break
 * (and the column order of eco_activity_detail and the dashboard's colours).
 */
public enum Work {
    MINING("mining", "채광"),
    FARMING("farming", "농사"),
    FISHING("fishing", "낚시"),
    MACHINES("machines", "기계"),
    HAULING("hauling", "운송"),
    BUILDING("building", "건축"),
    OTHER("other", "기타");

    public final String id;
    public final String ko;

    Work(String id, String ko) {
        this.id = id;
        this.ko = ko;
    }
}
