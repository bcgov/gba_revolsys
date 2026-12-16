package com.revolsys.swing.map.layer.record.style.panel;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.Rectangle;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import javax.swing.BorderFactory;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.Scrollable;
import javax.swing.SwingConstants;
import javax.swing.UIManager;

import org.jeometry.common.awt.WebColors;

import com.revolsys.collection.map.MapEx;
import com.revolsys.record.schema.RecordDefinition;
import com.revolsys.swing.Dialogs;
import com.revolsys.swing.SwingUtil;
import com.revolsys.swing.component.ValueField;
import com.revolsys.swing.field.ComboBox;
import com.revolsys.swing.map.layer.record.AbstractRecordLayer;
import com.revolsys.swing.map.layer.record.style.StyleCompatibility;
import com.revolsys.swing.map.layer.record.style.StyleFieldReference;
import com.revolsys.swing.map.layer.record.style.StyleFields;

/**
 * Maps the fields a saved style needs onto fields the target layer actually has.
 * <p>
 * Shown when a style references fields the target layer lacks. Leaving a field unmapped is
 * allowed -- the sub-styles using it simply will not match anything, and the caller warns
 * about that rather than letting it fail silently.
 * <p>
 * Laid out as a three-column grid (style field, where the style uses it, layer field to use
 * instead) with headings, under a short explanation. The grid takes any extra room when the
 * dialog is resized, and the middle column wraps.
 */
public final class FieldMappingDialog {
  /**
   * The grid of fields. Follows the viewport's width, so the "Used in" column wraps instead
   * of scrolling sideways, and fills its height, so the rows stay at the top.
   */
  private static class GridPanel extends JPanel implements Scrollable {
    private static final long serialVersionUID = 1L;

    private GridPanel() {
      super(new GridBagLayout());
      setOpaque(true);
      setBackground(UIManager.getColor("Table.background"));
    }

    @Override
    public Dimension getPreferredScrollableViewportSize() {
      return getPreferredSize();
    }

    @Override
    public int getScrollableBlockIncrement(final Rectangle visibleRect, final int orientation,
      final int direction) {
      return orientation == SwingConstants.VERTICAL ? visibleRect.height - 20
        : visibleRect.width - 20;
    }

    @Override
    public boolean getScrollableTracksViewportHeight() {
      return getParent() != null && getParent().getHeight() > getPreferredSize().height;
    }

    @Override
    public boolean getScrollableTracksViewportWidth() {
      return true;
    }

    @Override
    public int getScrollableUnitIncrement(final Rectangle visibleRect, final int orientation,
      final int direction) {
      return 16;
    }
  }

  /** Space between the columns, and above and below each row. */
  private static final int GUTTER = 12;

  private static final int ROW_SPACING = 6;

  private static final String UNMAPPED = "<leave unmapped>";

  private static void addCell(final JPanel grid, final JComponent component, final int column,
    final int row, final double weightX, final int fill, final Insets insets) {
    final GridBagConstraints constraints = new GridBagConstraints();
    constraints.gridx = column;
    constraints.gridy = row;
    constraints.weightx = weightX;
    constraints.fill = fill;
    constraints.anchor = GridBagConstraints.FIRST_LINE_START;
    constraints.insets = insets;
    grid.add(component, constraints);
  }

  /** Column headings, each underlined, with the same gutters as the rows below. */
  private static void addHeadings(final JPanel grid) {
    final String[] titles = {
      "Style field", "Used in the style", "Use this layer field instead"
    };
    Color rule = UIManager.getColor("Separator.foreground");
    if (rule == null) {
      rule = Color.GRAY;
    }
    for (int column = 0; column < titles.length; column++) {
      final JLabel heading = new JLabel(titles[column]);
      heading.setFont(SwingUtil.FONT.deriveFont(Font.BOLD));
      heading.setBorder(
        BorderFactory.createCompoundBorder(BorderFactory.createMatteBorder(0, 0, 1, 0, rule),
          BorderFactory.createEmptyBorder(0, 0, 4, 0)));
      final int right = column == titles.length - 1 ? GUTTER : 0;
      addCell(grid, heading, column, 0, column == 1 ? 1 : 0, GridBagConstraints.HORIZONTAL,
        new Insets(GUTTER / 2, GUTTER, ROW_SPACING, right));
    }
  }

  /**
   * Guesses a sensible default: an exact match first, then the candidate sharing the most
   * underscore-delimited words with the missing field. A field already guessed for another
   * row is not guessed again, as two style fields rarely mean the same layer field and a
   * value filter cannot test one field twice. Nor is a guess that, with those made so far,
   * would give a value filter two conditions on one field -- such as a field the filter
   * already tests -- so the dialog never opens showing a conflict.
   *
   * @param guesses the guesses made for the rows before this one, by missing field
   */
  private static String guess(final String missingField, final List<String> candidates,
    final Map<String, String> guesses, final MapEx style) {
    final Set<String> alreadyGuessed = new HashSet<>(guesses.values());
    final List<String> allowed = new ArrayList<>();
    final Map<String, String> mapping = new LinkedHashMap<>(guesses);
    for (final String candidate : candidates) {
      mapping.put(missingField, candidate);
      if (StyleFields.valueFilterConflicts(style, mapping).isEmpty()) {
        allowed.add(candidate);
      }
    }
    return guess(missingField, allowed, alreadyGuessed);
  }

  private static String guess(final String missingField, final List<String> candidates,
    final Set<String> alreadyGuessed) {
    for (final String candidate : candidates) {
      if (candidate.equalsIgnoreCase(missingField)) {
        return candidate;
      }
    }
    final String[] missingWords = missingField.toUpperCase().split("_");
    String best = null;
    int bestScore = 0;
    for (final String candidate : candidates) {
      if (alreadyGuessed.contains(candidate)) {
        continue;
      }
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

  private static String html(final String text) {
    return text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
  }

  /** What this dialog is for and what each choice does, plus any geometry warning. */
  private static JLabel newExplanation(final AbstractRecordLayer layer, final String styleName,
    final StyleCompatibility compatibility) {
    final int missingCount = compatibility.getMissingFields().size();
    final StringBuilder text = new StringBuilder("<html><body style='width: 600px'>");
    text.append("<p>The saved style <b>")
      .append(html(styleName))
      .append("</b> uses ")
      .append(missingCount == 1 ? "a field" : missingCount + " fields")
      .append(" that the layer <b>")
      .append(html(layer.getName()))
      .append("</b> doesn't have. Its labels and filters read those fields to decide what to")
      .append(" draw and what text to show.</p>")
      .append("<p style='margin-top: 6px'>For each field below, choose the field on this layer")
      .append(" that holds the same information, and the style will use it instead. The")
      .append(" most likely match has been chosen where one could be found.</p>")
      .append("<p style='margin-top: 6px'>Choose <i>")
      .append(html(UNMAPPED))
      .append("</i> if the layer has nothing equivalent: filters on that field won't match")
      .append(" any records, and labels won't show its value. The saved style itself is not")
      .append(" changed; the new fields only apply to this layer.</p>");
    if (compatibility.isGeometryTypeMismatch()) {
      text.append("<p style='margin-top: 6px'><b>Geometry type differs.</b> This style was")
        .append(" made for a ")
        .append(html(compatibility.getStyleGeometryType()))
        .append(" layer, and this layer is ")
        .append(html(compatibility.getLayerGeometryType()))
        .append(", so some symbols may not draw as intended.</p>");
    }
    text.append("</body></html>");
    final JLabel label = new JLabel(text.toString());
    label.setBorder(BorderFactory.createEmptyBorder(0, 0, 10, 0));
    return label;
  }

  /** Read-only text for the "Used in" column that wraps to the column's width. */
  private static JTextArea newWrappingText(final String text) {
    final JTextArea area = new JTextArea(text);
    area.setEditable(false);
    area.setFocusable(false);
    area.setOpaque(false);
    area.setLineWrap(true);
    area.setWrapStyleWord(true);
    area.setFont(SwingUtil.FONT);
    area.setBorder(null);
    // Small enough that the column can shrink; the grid gives it the spare width.
    area.setColumns(12);
    return area;
  }

  /**
   * Asks the user to map each missing field.
   *
   * The dialog will not close with a mapping that would give a value filter two conditions on
   * the same field (see {@link StyleFields#valueFilterConflicts}).
   *
   * @param style the style being applied, as saved.
   * @return the old-to-new field mapping, or null if cancelled. An empty map means the
   *         user chose to leave everything unmapped.
   */
  public static Map<String, String> showDialog(final AbstractRecordLayer layer,
    final String styleName, final StyleCompatibility compatibility, final MapEx style) {
    final List<StyleFieldReference> references = StyleFields.collect(style);

    final List<String> candidates = new ArrayList<>(layer.getFieldNames());
    final RecordDefinition recordDefinition = layer.getRecordDefinition();
    if (recordDefinition != null) {
      candidates.remove(recordDefinition.getGeometryFieldName());
    }

    final ValueField panel = new ValueField(new BorderLayout(), "fieldMapping", null);
    panel.setTitle("Map Fields - " + styleName + " onto " + layer.getName());
    panel.setBorder(BorderFactory.createEmptyBorder(10, 10, 4, 10));
    panel.add(newExplanation(layer, styleName, compatibility), BorderLayout.NORTH);

    final GridPanel grid = new GridPanel();
    addHeadings(grid);

    final Map<String, ComboBox<String>> fields = new LinkedHashMap<>();
    final Map<String, String> guesses = new LinkedHashMap<>();
    int row = 1;
    for (final String missingField : compatibility.getMissingFields()) {
      final List<String> options = new ArrayList<>();
      options.add(UNMAPPED);
      options.addAll(candidates);

      final ComboBox<String> comboBox = ComboBox.newComboBox("map_" + missingField, options,
        name -> UNMAPPED.equals(name) ? UNMAPPED : layer.getFieldTitle((String)name));
      final String guess = guess(missingField, candidates, guesses, style);
      if (guess != null) {
        guesses.put(missingField, guess);
      }
      comboBox.setSelectedItem(guess == null ? UNMAPPED : guess);
      comboBox.setToolTipText("The field on '" + layer.getName() + "' to use in place of "
        + missingField);

      final JLabel fieldLabel = new JLabel(missingField);
      fieldLabel.setFont(SwingUtil.FONT.deriveFont(Font.BOLD));
      // Line the label and the usage text up with the text inside the combo box.
      final int textTop = Math.max(0,
        (comboBox.getPreferredSize().height - fieldLabel.getPreferredSize().height) / 2);
      fieldLabel.setBorder(BorderFactory.createEmptyBorder(textTop, 0, 0, 0));
      final JTextArea usage = newWrappingText(usageOf(missingField, references));
      usage.setBorder(BorderFactory.createEmptyBorder(textTop, 0, 0, 0));

      final Insets cellInsets = new Insets(ROW_SPACING, GUTTER, ROW_SPACING, 0);
      addCell(grid, fieldLabel, 0, row, 0, GridBagConstraints.NONE, cellInsets);
      addCell(grid, usage, 1, row, 1, GridBagConstraints.HORIZONTAL, cellInsets);
      addCell(grid, comboBox, 2, row, 0, GridBagConstraints.HORIZONTAL,
        new Insets(ROW_SPACING, GUTTER, ROW_SPACING, GUTTER));
      fields.put(missingField, comboBox);
      row++;
    }
    // Takes up any spare height, keeping the rows at the top when the dialog is enlarged.
    final GridBagConstraints filler = new GridBagConstraints();
    filler.gridy = row;
    filler.gridwidth = 3;
    filler.weighty = 1;
    filler.fill = GridBagConstraints.BOTH;
    final JPanel fillerPanel = new JPanel();
    fillerPanel.setOpaque(false);
    grid.add(fillerPanel, filler);

    final JScrollPane scrollPane = new JScrollPane(grid);
    scrollPane.getVerticalScrollBar().setUnitIncrement(16);
    final int gridHeight = grid.getPreferredSize().height + 4;
    scrollPane.setPreferredSize(new Dimension(760, Math.max(140, Math.min(420, gridHeight))));
    // The wrapped "Used in" text can only work out its height once it knows its width, so
    // lay the grid out again whenever the width changes.
    scrollPane.getViewport().addComponentListener(new ComponentAdapter() {
      private int width = -1;

      @Override
      public void componentResized(final ComponentEvent event) {
        final int newWidth = event.getComponent().getWidth();
        if (newWidth != this.width) {
          this.width = newWidth;
          grid.revalidate();
        }
      }
    });
    panel.add(scrollPane, BorderLayout.CENTER);

    // Warns as soon as a choice would make a value filter test one field twice.
    final JLabel conflictWarning = new JLabel();
    conflictWarning.setForeground(WebColors.Red);
    conflictWarning.setBorder(BorderFactory.createEmptyBorder(8, 0, 0, 0));
    panel.add(conflictWarning, BorderLayout.SOUTH);
    final Runnable updateWarning = () -> {
      final List<String> conflicts = StyleFields.valueFilterConflicts(style, getMapping(fields));
      conflictWarning.setText(conflicts.isEmpty() ? "" : conflictMessage(conflicts, false));
      conflictWarning.setVisible(!conflicts.isEmpty());
    };
    for (final ComboBox<String> comboBox : fields.values()) {
      comboBox.addItemListener(event -> updateWarning.run());
    }
    updateWarning.run();

    while (true) {
      panel.showDialog();
      if (!panel.isSaved()) {
        return null;
      }
      final Map<String, String> mapping = getMapping(fields);
      final List<String> conflicts = StyleFields.valueFilterConflicts(style, mapping);
      if (conflicts.isEmpty()) {
        return mapping;
      }
      Dialogs.showMessageDialog(conflictMessage(conflicts, true), "Map Fields",
        JOptionPane.WARNING_MESSAGE);
    }
  }

  private static String conflictMessage(final List<String> conflicts, final boolean forDialog) {
    final StringBuilder text = new StringBuilder("<html><body style='width: ")
      .append(forDialog ? 400 : 600)
      .append("px'><p><b>Two conditions would test the same field.</b> A filter can only test")
      .append(" each field once, so one of them would be lost:</p><ul>");
    for (final String conflict : conflicts) {
      text.append("<li>").append(html(conflict)).append("</li>");
    }
    text.append("</ul><p>Map these fields to different layer fields, or leave one unmapped.")
      .append("</p></body></html>");
    return text.toString();
  }

  /** The chosen mapping, leaving out fields left unmapped. */
  private static Map<String, String> getMapping(final Map<String, ComboBox<String>> fields) {
    final Map<String, String> mapping = new LinkedHashMap<>();
    for (final Map.Entry<String, ComboBox<String>> entry : fields.entrySet()) {
      final String selected = entry.getValue().getSelectedItem();
      if (selected != null && !UNMAPPED.equals(selected)) {
        mapping.put(entry.getKey(), selected);
      }
    }
    return mapping;
  }

  /**
   * Every place in the style the field is used, one per line, e.g. "Filter in Roads &gt;
   * Highways".
   */
  private static String usageOf(final String fieldName,
    final List<StyleFieldReference> references) {
    final Set<String> usages = new LinkedHashSet<>();
    for (final StyleFieldReference reference : references) {
      if (reference.getFieldName().equalsIgnoreCase(fieldName)) {
        final String kind = reference.getKind().getLabel();
        final String capitalized = kind.isEmpty() ? kind
          : Character.toUpperCase(kind.charAt(0)) + kind.substring(1);
        usages.add(capitalized + " in " + reference.getRendererPath());
      }
    }
    return String.join("\n", usages);
  }

  private FieldMappingDialog() {
  }
}
