package com.revolsys.swing.map.layer.record.style;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;
import java.util.Set;
import java.util.regex.Matcher;

import com.revolsys.collection.map.MapEx;
import com.revolsys.io.map.MapObjectFactory;
import com.revolsys.record.filter.MultipleAttributeValuesFilter;
import com.revolsys.record.io.format.json.JsonObject;
import com.revolsys.record.query.SqlIdentifierScanner;
import com.revolsys.swing.map.layer.record.renderer.AbstractRecordLayerRenderer;
import com.revolsys.util.Property;

/**
 * Finds and rewrites the layer field references inside a serialized style.
 * <p>
 * Works on the style's JSON map rather than on live renderer objects, so it can analyse a
 * style read from disk that has never been attached to a layer -- which is exactly the
 * case when deciding whether a saved style can be applied to some other layer.
 * <p>
 * A style references fields in only three places:
 * <ol>
 * <li>a <code>textName</code> label, via <code>[FIELD]</code> tokens</li>
 * <li>a <code>filter</code> of type <code>sqlFilter</code>/<code>queryFilter</code>, as
 * columns in its <code>query</code></li>
 * <li>a <code>filter</code> of type <code>valueFilter</code>, as its map keys</li>
 * </ol>
 * These are the filter types {@link AbstractRecordLayerRenderer#getFilter} knows; keep the
 * two in step. Any other filter type an application registers is assumed to be
 * layer-agnostic and contributes nothing.
 * <p>
 * Nothing here needs to know which layer the style came from: the SQL scanner decides what
 * is a column structurally, so the style's own JSON is the only input.
 */
public final class StyleFields {
  private static final String KEY_FILTER = "filter";

  private static final String KEY_QUERY = "query";

  private static final String KEY_STYLES = "styles";

  private static final String KEY_TEXT_NAME = "textName";

  private static final String TYPE_QUERY_FILTER = "queryFilter";

  private static final String TYPE_SQL_FILTER = "sqlFilter";

  private static final String TYPE_VALUE_FILTER = "valueFilter";

  /** Every field reference in the style, in document order, duplicates included. */
  public static List<StyleFieldReference> collect(final MapEx style) {
    final List<StyleFieldReference> references = new ArrayList<>();
    collectDo(style, "", references);
    return references;
  }

  private static void collectDo(final MapEx renderer, final String parentPath,
    final List<StyleFieldReference> references) {
    if (renderer == null) {
      return;
    }
    final String path = childPath(parentPath, renderer.getString("name"));

    // Leaf renderers flatten their style's properties onto the renderer map, so textName
    // sits directly here. Check every renderer rather than only textStyle ones -- cheap,
    // and robust if another renderer gains a TextStyle later.
    final String textName = renderer.getString(KEY_TEXT_NAME);
    if (Property.hasValue(textName)) {
      final Matcher matcher = TextStyle.FIELD_PATTERN.matcher(textName);
      while (matcher.find()) {
        final String fieldPath = matcher.group(1);
        references.add(new StyleFieldReference(StyleFieldReference.Kind.TEXT_LABEL, fieldPath,
          firstSegment(fieldPath), path));
      }
    }

    final MapEx filter = getMap(renderer, KEY_FILTER);
    if (filter != null) {
      final String filterType = MapObjectFactory.getType(filter);
      if (TYPE_SQL_FILTER.equals(filterType) || TYPE_QUERY_FILTER.equals(filterType)) {
        final String query = filter.getString(KEY_QUERY);
        for (final SqlIdentifierScanner.Token token : SqlIdentifierScanner.tokens(query)) {
          references.add(new StyleFieldReference(StyleFieldReference.Kind.FILTER_QUERY,
            token.getText(), token.getFirstSegment(), path));
        }
      } else if (TYPE_VALUE_FILTER.equals(filterType)) {
        for (final String key : filter.keySet()) {
          if (!MultipleAttributeValuesFilter.isTypeKey(filter, key)) {
            references.add(new StyleFieldReference(StyleFieldReference.Kind.FILTER_VALUE, key,
              firstSegment(key), path));
          }
        }
      }
    }

    for (final MapEx child : getChildren(renderer)) {
      collectDo(child, path, references);
    }
  }

  private static String childPath(final String parentPath, final String name) {
    final String safeName = Property.hasValue(name) ? name : "(unnamed)";
    return parentPath.isEmpty() ? safeName : parentPath + " > " + safeName;
  }

  /** The distinct field names the style needs, preserving first-seen order. */
  public static Set<String> requiredFieldNames(final MapEx style) {
    final Set<String> fieldNames = new LinkedHashSet<>();
    for (final StyleFieldReference reference : collect(style)) {
      fieldNames.add(reference.getFieldName());
    }
    return fieldNames;
  }

  private static String firstSegment(final String fieldPath) {
    final int dotIndex = fieldPath.indexOf('.');
    return dotIndex == -1 ? fieldPath : fieldPath.substring(0, dotIndex);
  }

  @SuppressWarnings("unchecked")
  private static List<MapEx> getChildren(final MapEx renderer) {
    final List<MapEx> children = new ArrayList<>();
    final Object styles = renderer.getValue(KEY_STYLES);
    if (styles instanceof Collection) {
      for (final Object child : (Collection<Object>)styles) {
        if (child instanceof Map) {
          children.add(toMapEx((Map<String, Object>)child));
        }
      }
    }
    return children;
  }

  @SuppressWarnings("unchecked")
  private static MapEx getMap(final MapEx map, final String key) {
    final Object value = map.getValue(key);
    if (value instanceof Map) {
      return toMapEx((Map<String, Object>)value);
    }
    return null;
  }

  /**
   * The value filters in which <code>mapping</code> would give two conditions the same
   * field: two missing fields mapped to one layer field, or a field mapped onto one the
   * filter already tests. A value filter holds one value per field, so one of the conditions
   * could not be kept. Each entry describes one clash, for showing to the user; the list is
   * empty when there are none.
   */
  public static List<String> valueFilterConflicts(final MapEx style,
    final Map<String, String> mapping) {
    final List<String> conflicts = new ArrayList<>();
    if (style != null && mapping != null && !mapping.isEmpty()) {
      valueFilterConflictsDo(style, "", mapping, conflicts);
    }
    return conflicts;
  }

  private static void valueFilterConflictsDo(final MapEx renderer, final String parentPath,
    final Map<String, String> mapping, final List<String> conflicts) {
    final String path = childPath(parentPath, renderer.getString("name"));
    final MapEx filter = getMap(renderer, KEY_FILTER);
    if (filter != null && TYPE_VALUE_FILTER.equals(MapObjectFactory.getType(filter))) {
      // New field name (case-insensitive) to the original keys that would end up with it.
      final Map<String, List<String>> keysByNewName = new LinkedHashMap<>();
      for (final String key : filter.keySet()) {
        if (!MultipleAttributeValuesFilter.isTypeKey(filter, key)) {
          final String newName = remapFieldPath(key, mapping);
          keysByNewName.computeIfAbsent(newName.toUpperCase(), k -> new ArrayList<>()).add(key);
        }
      }
      for (final List<String> keys : keysByNewName.values()) {
        if (keys.size() > 1) {
          conflicts.add(path + ": " + String.join(" and ", keys) + " would both become "
            + remapFieldPath(keys.get(0), mapping));
        }
      }
    }
    for (final MapEx child : getChildren(renderer)) {
      valueFilterConflictsDo(child, path, mapping, conflicts);
    }
  }

  /** A copy of a JSON value: maps and collections are copied all the way down. */
  @SuppressWarnings("unchecked")
  private static Object deepCopy(final Object value) {
    if (value instanceof Map) {
      final JsonObject copy = JsonObject.hash();
      for (final Entry<String, Object> entry : ((Map<String, Object>)value).entrySet()) {
        copy.put(entry.getKey(), deepCopy(entry.getValue()));
      }
      return copy;
    } else if (value instanceof Collection) {
      final List<Object> copy = new ArrayList<>();
      for (final Object element : (Collection<Object>)value) {
        copy.add(deepCopy(element));
      }
      return copy;
    } else {
      return value;
    }
  }

  /**
   * A deep copy of the style with every reference to a field named in <code>mapping</code>
   * rewritten to its new name. Colours, widths, scale ranges, visibility and names all pass
   * through untouched. Nothing in the result is shared with <code>style</code>, so changing
   * one never changes the other.
   * <p>
   * Where a value filter would end up with two conditions on the same field (see
   * {@link #valueFilterConflicts}), that filter's fields are all left unrenamed rather than
   * dropping a condition. The filter then never matches more records than the style meant
   * to: a condition on a field the layer lacks matches nothing, and shows up as unresolved.
   * Callers should check for conflicts first and not let the user choose such a mapping.
   *
   * @param mapping old field name to new field name; entries are matched case-insensitively
   *          against the first segment of each reference. It is also the whole whitelist --
   *          a reference nobody asked to rename is copied through untouched.
   */
  public static JsonObject remap(final MapEx style, final Map<String, String> mapping) {
    if (style == null) {
      return null;
    }
    return remapDo(style, mapping == null ? Collections.emptyMap() : mapping);
  }

  @SuppressWarnings("unchecked")
  private static JsonObject remapDo(final MapEx renderer, final Map<String, String> mapping) {
    final JsonObject result = JsonObject.hash();
    for (final Entry<String, Object> entry : renderer.entrySet()) {
      final String key = entry.getKey();
      final Object value = entry.getValue();

      if (KEY_TEXT_NAME.equals(key) && value instanceof String) {
        result.put(key, remapTextName((String)value, mapping));

      } else if (KEY_FILTER.equals(key) && value instanceof Map) {
        result.put(key, remapFilter(toMapEx((Map<String, Object>)value), mapping));

      } else if (KEY_STYLES.equals(key) && value instanceof Collection) {
        final List<Object> children = new ArrayList<>();
        for (final Object child : (Collection<Object>)value) {
          if (child instanceof Map) {
            children.add(remapDo(toMapEx((Map<String, Object>)child), mapping));
          } else {
            children.add(deepCopy(child));
          }
        }
        result.put(key, children);

      } else {
        result.put(key, deepCopy(value));
      }
    }
    return result;
  }

  private static JsonObject remapFilter(final MapEx filter, final Map<String, String> mapping) {
    final String filterType = MapObjectFactory.getType(filter);

    if (TYPE_SQL_FILTER.equals(filterType) || TYPE_QUERY_FILTER.equals(filterType)) {
      final JsonObject result = (JsonObject)deepCopy(filter);
      final String query = filter.getString(KEY_QUERY);
      if (Property.hasValue(query)) {
        result.put(KEY_QUERY, SqlIdentifierScanner.rewrite(query, mapping));
      }
      return result;
    }

    if (TYPE_VALUE_FILTER.equals(filterType)) {
      // Rebuild rather than mutate so key order is preserved.
      final Map<String, String> newKeys = new LinkedHashMap<>();
      final Set<String> newNames = new HashSet<>();
      boolean clash = false;
      for (final String key : filter.keySet()) {
        if (!MultipleAttributeValuesFilter.isTypeKey(filter, key)) {
          final String newName = remapFieldPath(key, mapping);
          newKeys.put(key, newName);
          clash |= !newNames.add(newName.toUpperCase());
        }
      }
      final JsonObject result = JsonObject.hash();
      for (final Entry<String, Object> entry : filter.entrySet()) {
        final String key = entry.getKey();
        // On a clash keep every key as it was (see remap), rather than lose a condition.
        final String newKey = clash ? key : newKeys.getOrDefault(key, key);
        result.put(newKey, deepCopy(entry.getValue()));
      }
      return result;
    }

    return (JsonObject)deepCopy(filter);
  }

  /** Renames only the first segment, leaving any FK/code-table navigation intact. */
  private static String remapFieldPath(final String fieldPath,
    final Map<String, String> mapping) {
    final int dotIndex = fieldPath.indexOf('.');
    final String first = dotIndex == -1 ? fieldPath : fieldPath.substring(0, dotIndex);
    final String newName = valueIgnoreCase(mapping, first);
    if (newName == null) {
      return fieldPath;
    }
    return dotIndex == -1 ? newName : newName + fieldPath.substring(dotIndex);
  }

  private static String remapTextName(final String textName, final Map<String, String> mapping) {
    final Matcher matcher = TextStyle.FIELD_PATTERN.matcher(textName);
    final StringBuilder result = new StringBuilder();
    while (matcher.find()) {
      final String replacement = "[" + remapFieldPath(matcher.group(1), mapping) + "]";
      matcher.appendReplacement(result, Matcher.quoteReplacement(replacement));
    }
    matcher.appendTail(result);
    return result.toString();
  }

  private static MapEx toMapEx(final Map<String, Object> map) {
    if (map instanceof MapEx) {
      return (MapEx)map;
    }
    return JsonObject.hash(map);
  }

  private static String valueIgnoreCase(final Map<String, String> map, final String key) {
    final String value = map.get(key);
    if (value != null) {
      return value;
    }
    for (final Entry<String, String> entry : map.entrySet()) {
      if (entry.getKey().equalsIgnoreCase(key)) {
        return entry.getValue();
      }
    }
    return null;
  }

  private StyleFields() {
  }
}
