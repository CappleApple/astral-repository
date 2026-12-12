package com.cappleapple.astralrepository.logistics;

/** Quantities in an order are desired stock. Only an uncovered shortfall is new work. */
final class SupplyMath {
    static int shortfall(int goal, long onHand, long pending) {
        int missing = (int)(goal - com.cappleapple.astralrepository.platform.Backport.clamp(onHand, 0L, goal));
        return missing - (int)com.cappleapple.astralrepository.platform.Backport.clamp(pending, 0L, missing);
    }
    static int balance(long source, long target, int limit) {
        return source <= target ? 0 : (int)Math.min(limit, (source-target)/2);
    }
    static int overflow(long stock, long storedAtSite, int keep, int limit) {
        long elsewhere = Math.max(0L, stock - storedAtSite);
        return (int)com.cappleapple.astralrepository.platform.Backport.clamp(elsewhere - keep, 0L, limit);
    }
    static boolean needsStock(long available, int low, int high, boolean filling) {
        return available < (filling ? high : low);
    }
    private SupplyMath(){}
}
