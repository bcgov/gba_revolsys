package com.revolsys.record.query;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Finds the column references in a style's SQL filter query, and rewrites them.
 * <p>
 * A style's <code>sqlFilter</code>/<code>queryFilter</code> holds a raw SQL fragment. To
 * apply a style to a layer with different field names those column references have to be
 * renamed, and to report compatibility they have to be listed. Both need the same thing:
 * knowing which words in the query are columns and which are not.
 * <p>
 * The discrimination is purely structural: literals, comments, template variables,
 * numbers, function names and reserved words are skipped, and everything else is emitted as
 * a candidate. Nothing is checked against a list of the source layer's fields, so a style
 * can be analysed on its own. A word that survives but is not really a column costs only an
 * extra row in the field-mapping dialog, which the caller leaves unmapped; the opposite
 * error -- deciding a real column is not one -- would silently drop it from remapping and
 * leave a filter matching no records, so the rules below only ever exclude words that
 * cannot legally be an unquoted column name.
 * <p>
 * This is a scanner rather than a use of
 * {@link QueryValue#parseWhere} because there is no way back:
 * re-serializing a parsed condition needs a <code>RecordStore</code>, so a
 * parse/mutate/re-emit round trip would silently rewrite the user's query text. Scanning
 * also works on a style file that has never been attached to a layer, where no
 * <code>RecordDefinition</code> is available.
 */
public final class SqlIdentifierScanner {

  /** A word in the query that may be a column reference. */
  public static final class Token {
    private final int startIndex;

    private final int endIndex;

    private final String text;

    private final String firstSegment;

    Token(final int startIndex, final int endIndex, final String text) {
      this.startIndex = startIndex;
      this.endIndex = endIndex;
      this.text = text;
      final int dotIndex = text.indexOf('.');
      this.firstSegment = dotIndex == -1 ? text : text.substring(0, dotIndex);
    }

    public int getEndIndex() {
      return this.endIndex;
    }

    /**
     * The part before the first '.'. Only this has to exist on the layer -- the rest is
     * navigation through a foreign key or code table.
     */
    public String getFirstSegment() {
      return this.firstSegment;
    }

    /** The remainder after the first '.', or null when there is none. */
    public String getRemainder() {
      final int dotIndex = this.text.indexOf('.');
      return dotIndex == -1 ? null : this.text.substring(dotIndex + 1);
    }

    public int getStartIndex() {
      return this.startIndex;
    }

    public String getText() {
      return this.text;
    }

    @Override
    public String toString() {
      return this.text;
    }
  }

  /**
   * Words that can never be an unquoted column name. Deliberately excludes words that
   * plausibly could be a column name -- DATE, TIME, YEAR, NUMBER, TEXT, USER and the
   * like -- because excluding a real column is the damaging direction (see the class
   * comment). Type names in a CAST are handled by the AS rule in {@link #tokens} instead of
   * by listing every SQL type here.
   */
  private static final Set<String> KEYWORDS = new HashSet<>(
    Arrays.asList("AND", "OR", "NOT", "NULL", "IS", "IN", "LIKE", "ILIKE", "BETWEEN", "TRUE",
      "FALSE", "CASE", "WHEN", "THEN", "ELSE", "END", "NULLS", "ASC", "DESC", "CAST", "AS",
      "DISTINCT", "EXISTS", "ANY", "ALL", "SOME", "SELECT", "FROM", "WHERE", "GROUP", "HAVING",
      "ORDER", "BY", "JOIN", "INNER", "OUTER", "LEFT", "RIGHT", "FULL", "CROSS", "ON", "UNION",
      "INTERSECT", "MINUS", "EXCEPT", "ESCAPE", "COLLATE", "UNKNOWN", "CURRENT_DATE",
      "CURRENT_TIME", "CURRENT_TIMESTAMP", "CURRENT_USER", "LOCALTIME", "LOCALTIMESTAMP",
      "SYSDATE", "SYSTIMESTAMP"));

  private static boolean isIdentifierPart(final char c) {
    return Character.isLetterOrDigit(c) || c == '_' || c == '$' || c == '#';
  }

  private static boolean isIdentifierStart(final char c) {
    return Character.isLetter(c) || c == '_';
  }

  /** True when the word beginning at <code>start</code> is preceded by the keyword AS. */
  private static boolean isAfterAs(final String sql, final int start) {
    int i = start - 1;
    while (i >= 0 && Character.isWhitespace(sql.charAt(i))) {
      i--;
    }
    final int end = i + 1;
    while (i >= 0 && isIdentifierPart(sql.charAt(i))) {
      i--;
    }
    final int wordStart = i + 1;
    return end - wordStart == 2 && "AS".equalsIgnoreCase(sql.substring(wordStart, end));
  }

  /**
   * Rewrites the column references named in <code>renames</code> (old name to new name,
   * matched case-insensitively on the first segment). Everything the scanner did not emit
   * as a token -- whitespace, string literals, comments, template variables, functions,
   * keywords -- is copied through byte for byte.
   * <p>
   * <code>renames</code> is the whole whitelist: a token nobody asked to rename is left
   * alone, so a word the scanner emitted that was not really a column cannot be corrupted.
   */
  public static String rewrite(final String sql, final Map<String, String> renames) {
    if (sql == null || renames == null || renames.isEmpty()) {
      return sql;
    }
    final List<Token> tokens = tokens(sql);
    final StringBuilder result = new StringBuilder(sql.length());
    int copiedTo = 0;
    for (final Token token : tokens) {
      final String newName = valueIgnoreCase(renames, token.getFirstSegment());
      if (newName == null) {
        continue;
      }
      result.append(sql, copiedTo, token.getStartIndex());
      result.append(quoteIfNeeded(newName));
      final String remainder = token.getRemainder();
      if (remainder != null) {
        result.append('.').append(remainder);
      }
      copiedTo = token.getEndIndex();
    }
    result.append(sql, copiedTo, sql.length());
    return result.toString();
  }

  private static String quoteIfNeeded(final String name) {
    if (name.isEmpty()) {
      return name;
    }
    if (!isIdentifierStart(name.charAt(0))) {
      return '"' + name + '"';
    }
    for (int i = 1; i < name.length(); i++) {
      if (!isIdentifierPart(name.charAt(i))) {
        return '"' + name + '"';
      }
    }
    return name;
  }

  /**
   * The words in the query that may be column references. String literals, numbers,
   * comments, <code>{...}</code> template variables, function names, SQL keywords and the
   * word after an <code>AS</code> are all skipped.
   */
  public static List<Token> tokens(final String sql) {
    final List<Token> tokens = new ArrayList<>();
    if (sql == null) {
      return tokens;
    }
    final int length = sql.length();
    int i = 0;
    while (i < length) {
      final char c = sql.charAt(i);

      if (c == '\'') {
        // String literal. Without this, NAME = 'TRUCK_ROUTE_IND' would look like two
        // column references instead of one.
        i++;
        while (i < length) {
          if (sql.charAt(i) == '\'') {
            if (i + 1 < length && sql.charAt(i + 1) == '\'') {
              i += 2; // escaped quote
            } else {
              i++;
              break;
            }
          } else {
            i++;
          }
        }

      } else if (c == '{') {
        // RecordDefinitionSqlFilter expands these as UriTemplate variables, e.g.
        // '{username}'. They are not columns.
        while (i < length && sql.charAt(i) != '}') {
          i++;
        }
        if (i < length) {
          i++;
        }

      } else if (c == '-' && i + 1 < length && sql.charAt(i + 1) == '-') {
        while (i < length && sql.charAt(i) != '\n') {
          i++;
        }

      } else if (c == '/' && i + 1 < length && sql.charAt(i + 1) == '*') {
        i += 2;
        while (i + 1 < length && !(sql.charAt(i) == '*' && sql.charAt(i + 1) == '/')) {
          i++;
        }
        i = Math.min(i + 2, length);

      } else if (c == '"') {
        // Quoted identifier. Keep the quotes so the rewrite stays faithful.
        final int start = i;
        i++;
        while (i < length && sql.charAt(i) != '"') {
          i++;
        }
        if (i < length) {
          i++;
        }
        tokens.add(new Token(start, i, sql.substring(start, i)));

      } else if (Character.isDigit(c)) {
        while (i < length && (Character.isLetterOrDigit(sql.charAt(i)) || sql.charAt(i) == '.')) {
          i++;
        }

      } else if (isIdentifierStart(c)) {
        final int start = i;
        while (i < length && isIdentifierPart(sql.charAt(i))) {
          i++;
        }
        // Dotted paths are one token: A.B.C has first segment A.
        while (i < length && sql.charAt(i) == '.' && i + 1 < length
          && isIdentifierStart(sql.charAt(i + 1))) {
          i++;
          while (i < length && isIdentifierPart(sql.charAt(i))) {
            i++;
          }
        }
        final String text = sql.substring(start, i);
        final String upper = text.toUpperCase();

        int next = i;
        while (next < length && Character.isWhitespace(sql.charAt(next))) {
          next++;
        }
        final boolean isFunction = next < length && sql.charAt(next) == '(';

        // What follows AS is a type name (CAST(X AS VARCHAR)) or an alias, never a column.
        // Cheaper and safer than listing every SQL type name as a keyword.
        if (!isFunction && !KEYWORDS.contains(upper) && !isAfterAs(sql, start)) {
          tokens.add(new Token(start, i, text));
        }

      } else {
        i++;
      }
    }
    return tokens;
  }

  private static String valueIgnoreCase(final Map<String, String> map, final String key) {
    final String value = map.get(key);
    if (value != null) {
      return value;
    }
    for (final Map.Entry<String, String> entry : map.entrySet()) {
      if (entry.getKey().equalsIgnoreCase(key)) {
        return entry.getValue();
      }
    }
    return null;
  }

  private SqlIdentifierScanner() {
  }
}
