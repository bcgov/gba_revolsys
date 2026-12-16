package com.revolsys.record.filter;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Map.Entry;
import java.util.function.Predicate;

import org.jeometry.common.data.type.DataType;

import com.revolsys.collection.map.MapEx;
import com.revolsys.io.map.MapObjectFactory;
import com.revolsys.io.map.MapSerializer;
import com.revolsys.record.Records;
import com.revolsys.record.io.format.json.JsonObject;

/**
 * Filter Records by the value of the property.
 *
 * @author Paul Austin
 */
public class MultipleAttributeValuesFilter implements Predicate<MapEx>, MapSerializer {
  public static final String TYPE = "valueFilter";

  /**
   * True if <code>key</code> is the type discriminator of the filter definition
   * <code>filter</code> rather than a field. Mirrors {@link MapObjectFactory#getType}: "j:type"
   * always is, and "type" is only when there is no "j:type" -- otherwise it is a real field
   * called <code>type</code>.
   */
  public static boolean isTypeKey(final Map<String, ?> filter, final String key) {
    if (MapObjectFactory.TYPE.equals(key)) {
      return true;
    }
    return "type".equals(key) && !filter.containsKey(MapObjectFactory.TYPE);
  }

  /**
   * The field values of a filter definition read from JSON: a copy without its type
   * discriminator (see {@link #isTypeKey}). Left in, the discriminator would be compared as
   * a field no record has, and the filter would match nothing.
   * <p>
   * This is for definitions only. The constructor and {@link #setValues} take field values
   * and keep every key, so a filter built in code can test a field called <code>type</code>.
   */
  public static Map<String, Object> fieldValues(final Map<String, ? extends Object> definition) {
    final Map<String, Object> fieldValues = new LinkedHashMap<>(definition);
    if (fieldValues.containsKey(MapObjectFactory.TYPE)) {
      fieldValues.remove(MapObjectFactory.TYPE);
    } else {
      fieldValues.remove("type");
    }
    return fieldValues;
  }

  /** The values to match. */
  private Map<String, ? extends Object> values = Collections.emptyMap();

  /**
   * @param values the value each field must have. Every key is a field: for a filter
   *          definition read from JSON, pass {@link #fieldValues} of it.
   */
  public MultipleAttributeValuesFilter(final Map<String, ? extends Object> values) {
    setValues(values);
  }

  public Map<String, ? extends Object> getValues() {
    return this.values;
  }

  public void setValues(final Map<String, ? extends Object> values) {
    if (values == null) {
      this.values = Collections.emptyMap();
    } else {
      this.values = new LinkedHashMap<>(values);
    }
  }

  @Override
  public JsonObject toMap() {
    final JsonObject map = newTypeMap(TYPE);
    map.putAll(this.values);
    return map;
  }

  /**
   * Match the property on the data object with the required value.
   *
   * @param record The object.
   * @return True if the object matched the filter, false otherwise.
   */
  @Override
  public boolean test(final MapEx record) {
    for (final Entry<String, ? extends Object> entry : this.values.entrySet()) {
      final String fieldName = entry.getKey();
      final Object value = entry.getValue();
      final Object objectValue = Records.getFieldByPath(record, fieldName);
      if (objectValue == null) {
        if (value != null) {
          if (!DataType.equal(value, objectValue)) {
            return false;
          }
        }
      } else {
        if (!DataType.equal(objectValue, value)) {
          return false;
        }
      }
    }
    return true;
  }

  /**
   * @return the name
   */
  @Override
  public String toString() {
    return this.values.toString();
  }

}
