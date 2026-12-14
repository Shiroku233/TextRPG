package com.textrpg.app;

/** 存档/读档失败。消息直接给玩家看，所以要写成人话。 */
public class SaveException extends RuntimeException {

    public SaveException(String message) {
        super(message);
    }

    public SaveException(String message, Throwable cause) {
        super(message, cause);
    }
}
