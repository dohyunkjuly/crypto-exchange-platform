package com.exchange.marketdata.stream;

import com.fasterxml.jackson.annotation.JsonInclude;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record WsMessage<T>(String type, Long id, T data, Integer code, String message) {

    public static <T> WsMessage<T> push(String type, T data) {
        return new WsMessage<>(type, null, data, null, null);
    }

    public static <T> WsMessage<T> reply(Long id, String type, T data) {
        return new WsMessage<>(type, id, data, null, null);
    }

    public static WsMessage<Void> error(Long id, int code, String message) {
        return new WsMessage<>("error", id, null, code, message);
    }
}
