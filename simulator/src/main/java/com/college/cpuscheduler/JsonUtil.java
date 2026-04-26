package com.college.cpuscheduler;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

final class JsonUtil {
  private JsonUtil() {
  }

  static Object parse(String json) {
    Parser parser = new Parser(json == null ? "" : json);
    Object value = parser.parseValue();
    parser.skipWhitespace();
    if (!parser.isEnd()) {
      throw new IllegalArgumentException("Unexpected content after JSON value.");
    }
    return value;
  }

  static Map<String, Object> parseObject(String json) {
    Object value = parse(json);
    return asMap(value, "Expected a JSON object.");
  }

  static String stringify(Object value) {
    StringBuilder builder = new StringBuilder();
    writeJson(builder, value);
    return builder.toString();
  }

  static Map<String, Object> asMap(Object value, String errorMessage) {
    if (!(value instanceof Map<?, ?>)) {
      throw new IllegalArgumentException(errorMessage);
    }
    @SuppressWarnings("unchecked")
    Map<String, Object> cast = (Map<String, Object>) value;
    return cast;
  }

  static List<Object> asList(Object value, String errorMessage) {
    if (!(value instanceof List<?>)) {
      throw new IllegalArgumentException(errorMessage);
    }
    @SuppressWarnings("unchecked")
    List<Object> cast = (List<Object>) value;
    return cast;
  }

  private static void writeJson(StringBuilder builder, Object value) {
    if (value == null) {
      builder.append("null");
      return;
    }

    if (value instanceof String) {
      writeString(builder, (String) value);
      return;
    }

    if (value instanceof Number) {
      writeNumber(builder, (Number) value);
      return;
    }

    if (value instanceof Boolean) {
      builder.append(value);
      return;
    }

    if (value instanceof Map<?, ?>) {
      builder.append('{');
      boolean first = true;
      for (Map.Entry<?, ?> entry : ((Map<?, ?>) value).entrySet()) {
        if (!first) {
          builder.append(',');
        }
        first = false;
        writeString(builder, String.valueOf(entry.getKey()));
        builder.append(':');
        writeJson(builder, entry.getValue());
      }
      builder.append('}');
      return;
    }

    if (value instanceof List<?>) {
      builder.append('[');
      boolean first = true;
      for (Object item : (List<?>) value) {
        if (!first) {
          builder.append(',');
        }
        first = false;
        writeJson(builder, item);
      }
      builder.append(']');
      return;
    }

    writeString(builder, String.valueOf(value));
  }

  private static void writeNumber(StringBuilder builder, Number value) {
    if (value instanceof Double || value instanceof Float) {
      double number = value.doubleValue();
      if (!Double.isFinite(number)) {
        throw new IllegalArgumentException("JSON cannot encode non-finite numbers.");
      }
      builder.append(BigDecimal.valueOf(number).stripTrailingZeros().toPlainString());
      return;
    }

    builder.append(String.valueOf(value));
  }

  private static void writeString(StringBuilder builder, String value) {
    builder.append('"');
    for (int index = 0; index < value.length(); index += 1) {
      char character = value.charAt(index);
      switch (character) {
        case '"':
          builder.append("\\\"");
          break;
        case '\\':
          builder.append("\\\\");
          break;
        case '\b':
          builder.append("\\b");
          break;
        case '\f':
          builder.append("\\f");
          break;
        case '\n':
          builder.append("\\n");
          break;
        case '\r':
          builder.append("\\r");
          break;
        case '\t':
          builder.append("\\t");
          break;
        default:
          if (character < 0x20) {
            builder.append(String.format("\\u%04x", (int) character));
          } else {
            builder.append(character);
          }
      }
    }
    builder.append('"');
  }

  private static final class Parser {
    private final String text;
    private int index;

    private Parser(String text) {
      this.text = text;
      this.index = 0;
    }

    private Object parseValue() {
      skipWhitespace();
      if (isEnd()) {
        throw new IllegalArgumentException("Unexpected end of JSON input.");
      }

      char current = text.charAt(index);
      switch (current) {
        case '{':
          return parseObject();
        case '[':
          return parseArray();
        case '"':
          return parseString();
        case 't':
          return parseLiteral("true", Boolean.TRUE);
        case 'f':
          return parseLiteral("false", Boolean.FALSE);
        case 'n':
          return parseLiteral("null", null);
        default:
          if (current == '-' || Character.isDigit(current)) {
            return parseNumber();
          }
          throw new IllegalArgumentException("Unexpected character '" + current + "' in JSON input.");
      }
    }

    private Map<String, Object> parseObject() {
      expect('{');
      skipWhitespace();

      Map<String, Object> result = new LinkedHashMap<>();
      if (peek('}')) {
        index += 1;
        return result;
      }

      while (true) {
        skipWhitespace();
        String key = parseString();
        skipWhitespace();
        expect(':');
        Object value = parseValue();
        result.put(key, value);
        skipWhitespace();

        if (peek('}')) {
          index += 1;
          break;
        }

        expect(',');
      }

      return result;
    }

    private List<Object> parseArray() {
      expect('[');
      skipWhitespace();

      List<Object> result = new ArrayList<>();
      if (peek(']')) {
        index += 1;
        return result;
      }

      while (true) {
        result.add(parseValue());
        skipWhitespace();

        if (peek(']')) {
          index += 1;
          break;
        }

        expect(',');
      }

      return result;
    }

    private String parseString() {
      expect('"');
      StringBuilder builder = new StringBuilder();

      while (!isEnd()) {
        char current = text.charAt(index);
        index += 1;

        if (current == '"') {
          return builder.toString();
        }

        if (current == '\\') {
          if (isEnd()) {
            throw new IllegalArgumentException("Invalid escape sequence in JSON string.");
          }

          char escaped = text.charAt(index);
          index += 1;

          switch (escaped) {
            case '"':
              builder.append('"');
              break;
            case '\\':
              builder.append('\\');
              break;
            case '/':
              builder.append('/');
              break;
            case 'b':
              builder.append('\b');
              break;
            case 'f':
              builder.append('\f');
              break;
            case 'n':
              builder.append('\n');
              break;
            case 'r':
              builder.append('\r');
              break;
            case 't':
              builder.append('\t');
              break;
            case 'u':
              builder.append(parseUnicode());
              break;
            default:
              throw new IllegalArgumentException("Unsupported escape sequence: \\" + escaped);
          }

          continue;
        }

        builder.append(current);
      }

      throw new IllegalArgumentException("Unterminated JSON string.");
    }

    private char parseUnicode() {
      if (index + 4 > text.length()) {
        throw new IllegalArgumentException("Invalid unicode escape in JSON string.");
      }

      String hex = text.substring(index, index + 4);
      index += 4;

      try {
        return (char) Integer.parseInt(hex, 16);
      } catch (NumberFormatException error) {
        throw new IllegalArgumentException("Invalid unicode escape in JSON string.", error);
      }
    }

    private Object parseLiteral(String literal, Object value) {
      if (!text.startsWith(literal, index)) {
        throw new IllegalArgumentException("Invalid JSON literal.");
      }
      index += literal.length();
      return value;
    }

    private Number parseNumber() {
      int start = index;

      if (peek('-')) {
        index += 1;
      }

      parseDigits();

      boolean decimal = false;
      if (peek('.')) {
        decimal = true;
        index += 1;
        parseDigits();
      }

      if (peek('e') || peek('E')) {
        decimal = true;
        index += 1;
        if (peek('+') || peek('-')) {
          index += 1;
        }
        parseDigits();
      }

      String token = text.substring(start, index);
      try {
        return decimal ? Double.valueOf(token) : Long.valueOf(token);
      } catch (NumberFormatException error) {
        throw new IllegalArgumentException("Invalid JSON number: " + token, error);
      }
    }

    private void parseDigits() {
      if (isEnd() || !Character.isDigit(text.charAt(index))) {
        throw new IllegalArgumentException("Invalid JSON number.");
      }

      while (!isEnd() && Character.isDigit(text.charAt(index))) {
        index += 1;
      }
    }

    private void skipWhitespace() {
      while (!isEnd() && Character.isWhitespace(text.charAt(index))) {
        index += 1;
      }
    }

    private void expect(char expected) {
      if (isEnd() || text.charAt(index) != expected) {
        throw new IllegalArgumentException("Expected '" + expected + "' in JSON input.");
      }
      index += 1;
    }

    private boolean peek(char expected) {
      return !isEnd() && text.charAt(index) == expected;
    }

    private boolean isEnd() {
      return index >= text.length();
    }
  }
}
