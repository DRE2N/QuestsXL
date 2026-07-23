package de.erethon.questsxl.runtime;

import com.google.gson.JsonElement;

public interface RuntimeStateCodec<S> {
    JsonElement encode(S state);

    S decode(JsonElement value);
}
