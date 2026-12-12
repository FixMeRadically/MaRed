package com.fixmer.mared.handbook;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/** Immutable handbook text, examples and metadata. */
public final class MaredHandbookEntry {

    public final String id;                 // уникальный id ("mared.say", "vanilla.give")
    public final String name;               // отображаемое имя ("say", "@s", "if/else")
    public final String syntax;             // "say <текст> [scope=all|self]"
    public final String shortDescription;   // одна строка
    public final String fullDescription;    // многострочное описание (может быть null)
    public final String category;           // "Mared / Основы"
    public final String section;            // "Mared"
    public final boolean vanilla;           // true — ванильная команда
    public final boolean mared;             // true — Mared-команда

    public final List<Example> examples;

    public static final class Example {
        public final String code;           // "say \"Hello, $self\""
        public final String note;           // опциональное пояснение
        public Example(String code, String note) {
            this.code = code;
            this.note = note;
        }
    }

    public final List<Parameter> parameters;

    public static final class Parameter {
        public final String name;           // "text"
        public final String type;           // "string", "int", "expr", "..."
        public final String description;    // пояснение
        public final boolean optional;      // необязательный

        public Parameter(String name, String type, String description, boolean optional) {
            this.name = name;
            this.type = type;
            this.description = description;
            this.optional = optional;
        }
    }

    /** id других записей, на которые ссылаемся ("see also"). */
    public final List<String> seeAlso;

    /** Список "полезно знать" — предупреждения и нюансы. */
    public final List<String> notes;

    /** Теги для поиска: "мультиплеер", "singleplayer", "chat" и т.п. */
    public final List<String> tags;
    private volatile List<String> searchTerms;

    private MaredHandbookEntry(Builder b) {
        this.id = b.id;
        this.name = b.name;
        this.syntax = b.syntax;
        this.shortDescription = b.shortDescription;
        this.fullDescription = b.fullDescription;
        this.category = b.category;
        this.section = b.section;
        this.vanilla = b.vanilla;
        this.mared = b.mared;
        this.examples = List.copyOf(b.examples);
        this.parameters = List.copyOf(b.parameters);
        this.seeAlso = Collections.unmodifiableList(new ArrayList<>(b.seeAlso));
        this.notes = Collections.unmodifiableList(new ArrayList<>(b.notes));
        this.tags = Collections.unmodifiableList(new ArrayList<>(b.tags));
    }

    /** Первый пример для превью (или null). */
    public String firstExampleCode() {
        return examples.isEmpty() ? null : examples.get(0).code;
    }

    public boolean matches(String query) {
        if (query == null) return false;
        if (query.isEmpty()) return true;
        String needle = query.toLowerCase(Locale.ROOT);
        List<String> terms = searchTerms;
        if (terms == null) {
            terms = indexSearchTerms();
            searchTerms = terms;
        }
        for (String term : terms) {
            if (term.contains(needle)) return true;
        }
        return false;
    }

    private List<String> indexSearchTerms() {
        var terms = new ArrayList<String>();
        index(terms, id);
        index(terms, name);
        index(terms, syntax);
        index(terms, shortDescription);
        index(terms, fullDescription);
        index(terms, category);
        index(terms, section);
        for (Example example : examples) {
            index(terms, example.code);
            index(terms, example.note);
        }
        for (Parameter parameter : parameters) {
            index(terms, parameter.name);
            index(terms, parameter.type);
            index(terms, parameter.description);
        }
        for (String note : notes) index(terms, note);
        for (String tag : tags) index(terms, tag);
        return List.copyOf(terms);
    }

    private static void index(List<String> terms, String text) {
        if (text != null && !text.isEmpty()) terms.add(text.toLowerCase(Locale.ROOT));
    }

    public static Builder builder(String id, String name) {
        return new Builder(id, name);
    }

    public static final class Builder {
        final String id;
        final String name;

        String syntax = "";
        String shortDescription = "";
        String fullDescription = null;
        String category = "Misc";
        String section = "Misc";
        boolean vanilla = false;
        boolean mared = false;

        final List<Example> examples = new ArrayList<>(4);
        final List<Parameter> parameters = new ArrayList<>(4);
        final List<String> seeAlso = new ArrayList<>(4);
        final List<String> notes = new ArrayList<>(2);
        final List<String> tags = new ArrayList<>(4);

        private Builder(String id, String name) {
            this.id = id;
            this.name = name;
        }

        public Builder syntax(String s) { this.syntax = s == null ? "" : s; return this; }
        public Builder shortDescription(String s) { this.shortDescription = s == null ? "" : s; return this; }
        public Builder fullDescription(String s) { this.fullDescription = s; return this; }
        public Builder category(String s) { this.category = s; return this; }
        public Builder section(String s) { this.section = s; return this; }
        public Builder vanilla(boolean v) { this.vanilla = v; return this; }
        public Builder mared(boolean v) { this.mared = v; return this; }

        public Builder example(String code) { examples.add(new Example(code, null)); return this; }
        public Builder example(String code, String note) { examples.add(new Example(code, note)); return this; }

        public Builder param(String name, String type, String description) {
            parameters.add(new Parameter(name, type, description, false));
            return this;
        }
        public Builder paramOpt(String name, String type, String description) {
            parameters.add(new Parameter(name, type, description, true));
            return this;
        }

        public Builder see(String... ids) {
            for (String id : ids) seeAlso.add(id);
            return this;
        }

        public Builder note(String s) { notes.add(s); return this; }

        public Builder tags(String... ts) {
            for (String t : ts) tags.add(t);
            return this;
        }

        public MaredHandbookEntry build() {
            return new MaredHandbookEntry(this);
        }
    }
}
