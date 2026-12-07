package com.shengyidazi.crm.session;

import com.shengyidazi.crm.api.ApiException;
import java.util.UUID;

public final class StudioContext {
    private static final ThreadLocal<UUID> CURRENT = new ThreadLocal<>();
    private StudioContext() {}
    public static void set(UUID id) { CURRENT.set(id); }
    public static void clear() { CURRENT.remove(); }
    public static UUID id() {
        UUID id = CURRENT.get();
        if (id == null) throw new ApiException(401,"UNAUTHORIZED","请连接工作室后再操作");
        return id;
    }
}
