package com.revolsys.swing.map.layer.record.style;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

import com.revolsys.record.schema.RecordDefinition;
import com.revolsys.swing.map.layer.record.AbstractRecordLayer;
import com.revolsys.util.Property;

/** Whether a saved style can be applied to a layer as-is, and what is missing if not. */
public class StyleCompatibility {

  /** Point-ish, line-ish or polygon-ish: "point", "line" or "polygon". Null when unknown. */
  public static String geometryFamily(final String geometryType) {
    if (!Property.hasValue(geometryType)) {
      return null;
    }
    final String type = geometryType.toLowerCase();
    if (type.contains("point")) {
      return "point";
    }
    if (type.contains("linestring") || type.contains("line")) {
      return "line";
    }
    if (type.contains("polygon")) {
      return "polygon";
    }
    return null;
  }

  /**
   * Compares a style against a target layer.
   *
   * @param requiredFields the fields the style references, usually
   *          {@link StyleFields#requiredFieldNames}
   * @param styleGeometryType the geometry type of the layer the style was made for; empty
   *          when unknown
   * @param layer the layer it would be applied to
   */
  public static StyleCompatibility check(final Collection<String> requiredFields,
    final String styleGeometryType, final AbstractRecordLayer layer) {
    if (layer == null) {
      return new StyleCompatibility();
    }
    final Object layerType = layer.getGeometryType();
    return check(requiredFields, styleGeometryType, layer.getRecordDefinition(),
      layerType == null ? "" : layerType.toString());
  }

  /**
   * The Swing-free core, so it can be exercised without building a layer.
   *
   * @param recordDefinition the target layer's fields; null means nothing resolves
   * @param layerGeometryType the target layer's geometry type name
   */
  public static StyleCompatibility check(final Collection<String> requiredFields,
    final String styleGeometryType, final RecordDefinition recordDefinition,
    final String layerGeometryType) {
    final StyleCompatibility result = new StyleCompatibility();

    for (final String fieldName : requiredFields) {
      if (recordDefinition == null || !recordDefinition.hasField(fieldName)) {
        result.missingFields.add(fieldName);
      }
    }

    result.styleGeometryType = styleGeometryType == null ? "" : styleGeometryType;
    result.layerGeometryType = layerGeometryType == null ? "" : layerGeometryType;

    final String styleFamily = geometryFamily(result.styleGeometryType);
    final String layerFamily = geometryFamily(result.layerGeometryType);
    result.geometryTypeMismatch = styleFamily != null && layerFamily != null
      && !styleFamily.equals(layerFamily);

    return result;
  }

  private final List<String> missingFields = new ArrayList<>();

  private boolean geometryTypeMismatch;

  private String styleGeometryType = "";

  private String layerGeometryType = "";

  public String getLayerGeometryType() {
    return this.layerGeometryType;
  }

  /** Fields the style references that the target layer does not have. */
  public List<String> getMissingFields() {
    return this.missingFields;
  }

  public String getStyleGeometryType() {
    return this.styleGeometryType;
  }

  /**
   * True when the style was built for a different kind of geometry. A warning, never a
   * block: marker and text sub-styles are often still wanted.
   */
  public boolean isGeometryTypeMismatch() {
    return this.geometryTypeMismatch;
  }

  public boolean isHasMissingFields() {
    return !this.missingFields.isEmpty();
  }

  /** True when the style can be applied without any user input. */
  public boolean isClean() {
    return this.missingFields.isEmpty() && !this.geometryTypeMismatch;
  }
}
