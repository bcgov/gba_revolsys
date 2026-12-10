package com.revolsys.swing.map.layer.record.style;

/** One place in a style where a layer field is referenced. */
public class StyleFieldReference {
  public enum Kind {
    /** A <code>[FIELD]</code> token in a text label. */
    TEXT_LABEL("label"),
    /** A column in an sqlFilter/queryFilter query. */
    FILTER_QUERY("filter"),
    /** A key in a valueFilter. */
    FILTER_VALUE("filter");

    private final String label;

    Kind(final String label) {
      this.label = label;
    }

    public String getLabel() {
      return this.label;
    }
  }

  private final Kind kind;

  private final String fieldPath;

  private final String fieldName;

  private final String rendererPath;

  public StyleFieldReference(final Kind kind, final String fieldPath, final String fieldName,
    final String rendererPath) {
    this.kind = kind;
    this.fieldPath = fieldPath;
    this.fieldName = fieldName;
    this.rendererPath = rendererPath;
  }

  /** The part that must exist on the layer: everything before the first '.'. */
  public String getFieldName() {
    return this.fieldName;
  }

  /** The full reference as written, e.g. <code>STRUCTURED_NAME_1_ID.FULL_NAME</code>. */
  public String getFieldPath() {
    return this.fieldPath;
  }

  public Kind getKind() {
    return this.kind;
  }

  /**
   * Breadcrumb of renderer names, e.g. <code>Roads &gt; Routing &gt; Truck Routes</code>.
   * Display only -- renderer names are not stable across an apply, so never key logic on
   * this.
   */
  public String getRendererPath() {
    return this.rendererPath;
  }

  @Override
  public String toString() {
    return this.fieldPath + " (" + this.kind.getLabel() + " in " + this.rendererPath + ")";
  }
}
