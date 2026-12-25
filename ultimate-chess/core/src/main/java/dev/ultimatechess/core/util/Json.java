package dev.ultimatechess.core.util;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;

/** The JSON configuration shared by saved files and the network protocol. */
public final class Json {
    public static final Gson GSON = new GsonBuilder().disableHtmlEscaping().create();
    public static final Gson PRETTY = new GsonBuilder().disableHtmlEscaping().setPrettyPrinting().create();

    private Json() {
    }
}
