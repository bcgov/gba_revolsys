package com.revolsys.swing.map.layer.record.style.panel;

import java.awt.BorderLayout;
import java.awt.Dimension;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import javax.swing.JLabel;
import javax.swing.JScrollPane;

import org.jdesktop.swingx.VerticalLayout;

import com.revolsys.swing.Borders;
import com.revolsys.swing.component.BasePanel;
import com.revolsys.swing.component.ValueField;
import com.revolsys.swing.field.ComboBox;
import com.revolsys.swing.layout.GroupLayouts;
import com.revolsys.swing.map.layer.record.AbstractRecordLayer;
import com.revolsys.record.schema.RecordDefinition;

import com.revolsys.swing.map.layer.record.style.StyleCompatibility;
import com.revolsys.swing.map.layer.record.style.StyleFieldReference;

/**
 * Maps the fields a saved style needs onto fields the target layer actually has.
 * <p>
 * Shown when a style references fields the target layer lacks. Leaving a field unmapped is
 * allowed -- the sub-styles using it simply will not match anything, and the caller warns
 * about that rather than letting it fail silently.
 */
public final class FieldMappingDialog {
  private static final String UNMAPPED = "<leave unmapped>";

  /**
   * Guesses a sensible default: an exact match first, then the candidate sharing the most
   * underscore-delimited words with the missing field.
   */
  private static String guess(final String missingField, final List<String> candidates) {
    for (final String candidate : candidates) {
      if (candidate.equalsIgnoreCase(missingField)) {
        return candidate;
      }
    }
    final String[] missingWords = missingField.toUpperCase().split("_");
    String best = null;
    int bestScore = 0;
    for (final String candidate : candidates) {
      final String upperCandidate = candidate.toUpperCase();
      int score = 0;
      for (final String word : missingWords) {
        if (word.length() > 2 && upperCandidate.contains(word)) {
          score++;
        }
      }
      if (score > bestScore) {
        bestScore = score;
        best = candidate;
      }
    }
    return best;
  }

  /**
   * Asks the user to map each missing field.
   *
   * @return the old-to-new field mapping, or null if cancelled. An empty map means the
   *         user chose to leave everything unmapped.
   */
  public static Map<String, String> showDialog(final AbstractRecordLayer layer,
    final String styleName, final StyleCompatibility compatibility,
    final List<StyleFieldReference> references) {

    final List<String> candidates = new ArrayList<>(layer.getFieldNames());
    final RecordDefinition recordDefinition = layer.getRecordDefinition();
    if (recordDefinition != null) {
      candidates.remove(recordDefinition.getGeometryFieldName());
    }

    final ValueField panel = new ValueField(new VerticalLayout(5), "fieldMapping", null);
    panel.setTitle("Map Fields for " + styleName);

    if (compatibility.isGeometryTypeMismatch()) {
      panel.add(new JLabel("<html><p><b>Geometry type differs.</b> This style was made for a "
        + compatibility.getStyleGeometryType() + " layer; '" + layer.getName() + "' is "
        + compatibility.getLayerGeometryType()
        + ".</p><p>Some symbols may not draw as intended.</p></html>"));
    }

    final BasePanel fieldsPanel = new BasePanel();
    Borders.titled(fieldsPanel, "Fields this style needs that '" + layer.getName() + "' lacks");

    final Map<String, ComboBox<String>> fields = new LinkedHashMap<>();
    for (final String missingField : compatibility.getMissingFields()) {
      final List<String> options = new ArrayList<>();
      options.add(UNMAPPED);
      options.addAll(candidates);

      final ComboBox<String> comboBox = ComboBox.newComboBox("map_" + missingField, options,
        name -> UNMAPPED.equals(name) ? UNMAPPED : layer.getFieldTitle((String)name));
      final String guess = guess(missingField, candidates);
      comboBox.setSelectedItem(guess == null ? UNMAPPED : guess);

      fieldsPanel.add(new JLabel(missingField));
      fieldsPanel.add(new JLabel(usageOf(missingField, references)));
      fieldsPanel.add(comboBox);
      fields.put(missingField, comboBox);
    }
    GroupLayouts.makeColumns(fieldsPanel, 3, false);

    final JScrollPane scrollPane = new JScrollPane(fieldsPanel);
    scrollPane.setPreferredSize(new Dimension(680, Math.min(400, 60 + fields.size() * 34)));
    final BasePanel centre = new BasePanel(new BorderLayout());
    centre.add(scrollPane, BorderLayout.CENTER);
    panel.add(centre);

    panel.showDialog();
    if (!panel.isSaved()) {
      return null;
    }

    final Map<String, String> mapping = new LinkedHashMap<>();
    for (final Map.Entry<String, ComboBox<String>> entry : fields.entrySet()) {
      final String selected = entry.getValue().getSelectedItem();
      if (selected != null && !UNMAPPED.equals(selected)) {
        mapping.put(entry.getKey(), selected);
      }
    }
    return mapping;
  }

  /** Where in the style the field is used, for the middle column. */
  private static String usageOf(final String fieldName,
    final List<StyleFieldReference> references) {
    for (final StyleFieldReference reference : references) {
      if (reference.getFieldName().equalsIgnoreCase(fieldName)) {
        return reference.getKind().getLabel() + " in " + reference.getRendererPath();
      }
    }
    return "";
  }

  private FieldMappingDialog() {
  }
}
