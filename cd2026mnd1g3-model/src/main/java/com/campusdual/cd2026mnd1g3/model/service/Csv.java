package com.campusdual.cd2026mnd1g3.model.service;

import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

/** CSV compatible con Excel en español. */
final class Csv {
    private Csv() {}

    /** Lee UTF-8 y, si no lo es, Windows-1252 (lo que suele guardar Excel). */
    static String decode(byte[] data) {
        try {
            return StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(data)).toString().replace("\uFEFF", "");
        } catch (CharacterCodingException exception) {
            return new String(data, Charset.forName("windows-1252"));
        }
    }

    /** Separa filas y campos; detecta ';' o ',' en la cabecera y admite comillas dobladas. */
    static List<List<String>> parse(String text) {
        String source = text.replace("\r\n", "\n").replace('\r', '\n');
        String header = source.lines().findFirst().orElse("");
        char separator = header.chars().filter(c -> c == ';').count() >= header.chars().filter(c -> c == ',').count() ? ';' : ',';
        List<List<String>> rows = new ArrayList<>();
        List<String> row = new ArrayList<>();
        StringBuilder cell = new StringBuilder();
        boolean quoted = false;
        for (int i = 0; i < source.length(); i++) {
            char c = source.charAt(i);
            if (quoted) {
                if (c != '"') cell.append(c);
                else if (i + 1 < source.length() && source.charAt(i + 1) == '"') cell.append(source.charAt(++i));
                else quoted = false;
            } else if (c == '"') {
                quoted = true;
            } else if (c == separator || c == '\n') {
                row.add(unescape(cell.toString()));
                cell.setLength(0);
                if (c == '\n') {
                    rows.add(row);
                    row = new ArrayList<>();
                }
            } else {
                cell.append(c);
            }
        }
        if (!cell.isEmpty() || !row.isEmpty()) {
            row.add(unescape(cell.toString()));
            rows.add(row);
        }
        return rows;
    }

    static String line(List<String> cells) {
        return cells.stream().map(Csv::escape).collect(Collectors.joining(";")) + "\r\n";
    }

    /** Neutraliza fórmulas de Excel con un apóstrofo y entrecomilla cuando hace falta. */
    private static String escape(String value) {
        if (value == null) return "";
        String safe = isFormula(value) ? "'" + value : value;
        return safe.matches("(?s).*[;,\"\r\n].*") ? "\"" + safe.replace("\"", "\"\"") + "\"" : safe;
    }

    private static String unescape(String value) {
        String trimmed = value.trim();
        return trimmed.startsWith("'") && isFormula(trimmed.substring(1)) ? trimmed.substring(1) : trimmed;
    }

    private static boolean isFormula(String value) {
        return !value.isEmpty() && "=+-@\t\r".indexOf(value.charAt(0)) >= 0;
    }
}
