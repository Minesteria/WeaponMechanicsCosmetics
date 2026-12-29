/*
 * Copyright (c) 2026. All rights reserved. Distribution of this file, similar
 * files, related files, or related projects is strictly controlled.
 */

package com.cjcrafter.weaponmechanicscosmetics.animation.profile;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import com.google.gson.Strictness;
import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonToken;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.io.Reader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * A JSON value which knows where it came from, so every problem can be reported precisely.
 */
record JsonData(@NotNull Path file, @NotNull String key, @Nullable JsonElement element) {

    /**
     * Reads the file, and checks that it is an object with the given schema.
     */
    static @NotNull JsonData read(Path file, String schema) throws IOException {
        JsonElement root;
        try (Reader reader = Files.newBufferedReader(file); JsonReader json = new JsonReader(reader)) {
            json.setStrictness(Strictness.STRICT);
            try {
                root = parse(file, json);
                if (json.peek() != JsonToken.END_DOCUMENT)
                    throw new AnimationDataException(file, "$", "unexpected content after the end of the JSON");
            } catch (AnimationDataException ex) {
                throw ex;
            } catch (IOException | IllegalStateException | NumberFormatException ex) {
                AnimationDataException exception = new AnimationDataException(file, keyOf(json), "invalid JSON: " + ex.getMessage());
                exception.initCause(ex);
                throw exception;
            }
        }

        JsonData data = new JsonData(file, "$", root);
        String actual = data.get("schema").string();
        if (!actual.equals(schema))
            throw data.get("schema").error("expected \"" + schema + "\", got \"" + actual + "\"");
        return data;
    }

    // Gson silently accepts duplicate keys, so build the tree here
    private static JsonElement parse(Path file, JsonReader json) throws IOException {
        switch (json.peek()) {
            case BEGIN_OBJECT -> {
                JsonObject object = new JsonObject();
                json.beginObject();
                while (json.hasNext()) {
                    String name = json.nextName();
                    if (object.has(name))
                        throw new AnimationDataException(file, keyOf(json), "duplicate key");
                    object.add(name, parse(file, json));
                }
                json.endObject();
                return object;
            }
            case BEGIN_ARRAY -> {
                JsonArray array = new JsonArray();
                json.beginArray();
                while (json.hasNext())
                    array.add(parse(file, json));
                json.endArray();
                return array;
            }
            case STRING -> {
                return new JsonPrimitive(json.nextString());
            }
            case NUMBER -> {
                return new JsonPrimitive(json.nextDouble());
            }
            case BOOLEAN -> {
                return new JsonPrimitive(json.nextBoolean());
            }
            default -> {
                json.nextNull();
                return JsonNull.INSTANCE;
            }
        }
    }

    private static String keyOf(JsonReader json) {
        String path = json.getPath();
        return path.startsWith("$.") ? path.substring(2) : path;
    }

    AnimationDataException error(String problem) {
        return new AnimationDataException(file, key, problem);
    }

    boolean isMissing() {
        return element == null;
    }

    boolean isNull() {
        return element == null || element.isJsonNull();
    }

    private AnimationDataException wrongType(String expected) {
        return error(element == null ? "missing, expected " + expected : "expected " + expected + ", got " + element);
    }

    private JsonObject object() throws AnimationDataException {
        if (element == null || !element.isJsonObject())
            throw wrongType("an object");
        return element.getAsJsonObject();
    }

    JsonData get(String name) throws AnimationDataException {
        return new JsonData(file, key.equals("$") ? name : key + "." + name, object().get(name));
    }

    Map<String, JsonData> entries() throws AnimationDataException {
        Map<String, JsonData> entries = new LinkedHashMap<>();
        for (String name : object().keySet())
            entries.put(name, get(name));
        return entries;
    }

    List<JsonData> list() throws AnimationDataException {
        if (element == null || !element.isJsonArray())
            throw wrongType("a list");
        List<JsonData> list = new ArrayList<>();
        for (JsonElement child : element.getAsJsonArray())
            list.add(new JsonData(file, key + "[" + list.size() + "]", child));
        return list;
    }

    /**
     * Returns a list with exactly 1 number for each name.
     */
    List<JsonData> tuple(String... names) throws AnimationDataException {
        List<JsonData> list = list();
        if (list.size() != names.length)
            throw error("expected [" + String.join(", ", names) + "], got " + list.size() + " elements");
        return list;
    }

    String string() throws AnimationDataException {
        if (!(element instanceof JsonPrimitive primitive) || !primitive.isString())
            throw wrongType("a string");
        if (primitive.getAsString().isBlank())
            throw error("must not be blank");
        return primitive.getAsString();
    }

    boolean bool() throws AnimationDataException {
        if (!(element instanceof JsonPrimitive primitive) || !primitive.isBoolean())
            throw wrongType("true or false");
        return primitive.getAsBoolean();
    }

    double number() throws AnimationDataException {
        if (!(element instanceof JsonPrimitive primitive) || !primitive.isNumber())
            throw wrongType("a number");
        return primitive.getAsDouble();
    }

    double number(int min, int max) throws AnimationDataException {
        double value = number();
        if (!(value >= min && value <= max))
            throw error("must be " + min + ".." + max + ", got " + value);
        return value;
    }

    double unit() throws AnimationDataException {
        return number(0, 1);
    }

    int integer(int min, int max) throws AnimationDataException {
        double value = number();
        if (value != Math.rint(value))
            throw error("expected a whole number, got " + value);
        if (value < min || value > max)
            throw error("must be " + min + ".." + max + ", got " + (long) value);
        return (int) value;
    }

    /**
     * Returns a list of unique strings.
     */
    List<String> names() throws AnimationDataException {
        List<String> names = new ArrayList<>();
        for (JsonData child : list()) {
            String name = child.string();
            if (names.contains(name))
                throw child.error("duplicate \"" + name + "\"");
            names.add(name);
        }
        return List.copyOf(names);
    }

    Map<String, String> strings() throws AnimationDataException {
        Map<String, String> strings = new LinkedHashMap<>();
        for (Map.Entry<String, JsonData> entry : entries().entrySet())
            strings.put(entry.getKey(), entry.getValue().string());
        return strings;
    }
}
