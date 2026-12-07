package com.shengyidazi.crm.api;

import com.google.gson.JsonObject;

public class ApiError extends Exception {
    public final int status;public final String code;public final JsonObject details;public final String requestId;
    public ApiError(int status,String code,String message,JsonObject details,String requestId) {
        super(message);this.status=status;this.code=code;this.details=details;this.requestId=requestId;
    }
}
