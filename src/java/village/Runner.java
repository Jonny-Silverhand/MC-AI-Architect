package village;

/** One outstanding command at a time. Caller invalidates this object on session changes. */
final class Runner {
    interface Port {
        // Throw on any conflict, including an unloaded chunk or unavailable command.
        int missing(Plan.Step step);
        default void beforeSend(Plan.Step step){}
        void send(String command);
    }

    final Plan plan;
    private final Port port;
    private int next;
    private boolean waiting;
    private long sentAt;
    private long earliest;
    int sent;

    Runner(Plan plan, Port port) { this.plan = plan; this.port = port; }
    int checkAll() {
        int count = 0;
        for (var step : plan.steps) count += port.missing(step);
        return count;
    }
    int percent() { return next*100/plan.steps.size(); }
    String progress() { return next + "/" + plan.steps.size() + " 批，已发送 " + sent + " 条"; }
    boolean tick(long ms) {
        if (ms < earliest) return false;
        for (int skip=0; skip<64 && next < plan.steps.size(); skip++) {
            var step = plan.steps.get(next);
            int missing = port.missing(step);
            if (missing == 0) {
                waiting = false;
                next++;
                continue;
            }
            if (waiting) {
                if (ms-sentAt >= 10000) throw new IllegalStateException("等待方块同步超时，未重发。位置 " + step.pos());
                return false;
            }
            port.beforeSend(step);
            waiting = true;
            sentAt = ms;
            earliest = ms+550;
            sent++;
            port.send(step.command());
            return false;
        }
        return next == plan.steps.size();
    }
}
