import javax.swing.*;
import javax.swing.table.DefaultTableModel;
import java.awt.*;
import java.awt.event.*;
import java.io.*;
import java.sql.*;
import java.util.*;
import java.util.List;

public class ItineraryGenerator extends JFrame {
    // DB config - update to your settings
    private static final String DB_URL = "jdbc:mysql://localhost:3306/travel_project?useSSL=false&serverTimezone=UTC";
    private static final String DB_USER = "root";
    private static final String DB_PASS = "your_password_here";

    private JTextField cityField;
    private JSpinner daysSpinner;
    private JComboBox<String> categoryCombo;
    private JButton genButton;
    private JButton exportButton;
    private JTable table;
    private DefaultTableModel tableModel;

    // Last generated itinerary to export
    private Map<Integer, List<String>> lastItinerary = new LinkedHashMap<>();

    public ItineraryGenerator() {
        super("Automatic Itinerary Generator");
        initUI();
        setSize(800, 500);
        setDefaultCloseOperation(EXIT_ON_CLOSE);
        setLocationRelativeTo(null);
    }

    private void initUI() {
        JPanel top = new JPanel(new FlowLayout(FlowLayout.LEFT));
        top.add(new JLabel("City:"));
        cityField = new JTextField(12);
        top.add(cityField);

        top.add(new JLabel("Days:"));
        daysSpinner = new JSpinner(new SpinnerNumberModel(3, 1, 30, 1));
        top.add(daysSpinner);

        top.add(new JLabel("Trip type:"));
        categoryCombo = new JComboBox<>(new String[]{"Adventure", "Nature", "Historical", "Family", "Spiritual", "Any"});
        top.add(categoryCombo);

        genButton = new JButton("Generate Itinerary");
        top.add(genButton);

        exportButton = new JButton("Export to TXT");
        exportButton.setEnabled(false);
        top.add(exportButton);

        add(top, BorderLayout.NORTH);

        // Table
        tableModel = new DefaultTableModel(new Object[]{"Day", "Places (comma separated)"}, 0) {
            public boolean isCellEditable(int row, int column) { return false; }
        };
        table = new JTable(tableModel);
        add(new JScrollPane(table), BorderLayout.CENTER);

        // Actions
        genButton.addActionListener(e -> onGenerate());
        exportButton.addActionListener(e -> onExport());
    }

    private void onGenerate() {
        String city = cityField.getText().trim();
        int days = (Integer) daysSpinner.getValue();
        String category = (String) categoryCombo.getSelectedItem();

        if (city.isEmpty()) {
            JOptionPane.showMessageDialog(this, "Enter a city.", "Input required", JOptionPane.WARNING_MESSAGE);
            return;
        }

        List<String> places = fetchPlacesFromDB(city, category.equals("Any") ? null : category);
        if (places.isEmpty()) {
            JOptionPane.showMessageDialog(this, "No places found for given city/category.", "No data", JOptionPane.INFORMATION_MESSAGE);
            return;
        }

        lastItinerary = distributePlacesAcrossDays(places, days);
        populateTable(lastItinerary);
        exportButton.setEnabled(true);
    }

    private List<String> fetchPlacesFromDB(String city, String category) {
        List<String> results = new ArrayList<>();
        String sql = (category == null)
                ? "SELECT place_name FROM places WHERE city = ? ORDER BY id"
                : "SELECT place_name FROM places WHERE city = ? AND category = ? ORDER BY id";

        try (Connection conn = DriverManager.getConnection(DB_URL, DB_USER, DB_PASS);
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, city);
            if (category != null) ps.setString(2, category);
            ResultSet rs = ps.executeQuery();
            while (rs.next()) results.add(rs.getString("place_name"));
            rs.close();
        } catch (SQLException e) {
            JOptionPane.showMessageDialog(this, "DB error: " + e.getMessage(), "Database Error", JOptionPane.ERROR_MESSAGE);
            e.printStackTrace();
        }
        return results;
    }

    /**
     * Distribute places across days as evenly as possible preserving order.
     */
    private Map<Integer, List<String>> distributePlacesAcrossDays(List<String> places, int days) {
        Map<Integer, List<String>> map = new LinkedHashMap<>();
        for (int i = 1; i <= days; i++) map.put(i, new ArrayList<>());

        int total = places.size();
        int perDayBase = total / days;
        int remainder = total % days;
        // We'll fill day by day preserving order
        int index = 0;
        for (int day = 1; day <= days; day++) {
            int take = perDayBase + (remainder > 0 ? 1 : 0);
            remainder = Math.max(0, remainder - 1);
            for (int t = 0; t < take && index < total; t++) {
                map.get(day).add(places.get(index++));
            }
        }
        // If any leftover (shouldn't happen), append to last day
        while (index < total) map.get(days).add(places.get(index++));
        // Remove empty trailing days (if days > total)
        map.entrySet().removeIf(e -> e.getValue().isEmpty());
        return map;
    }

    private void populateTable(Map<Integer, List<String>> itinerary) {
        tableModel.setRowCount(0);
        for (Map.Entry<Integer,List<String>> e : itinerary.entrySet()) {
            String joined = String.join(", ", e.getValue());
            tableModel.addRow(new Object[] { "Day " + e.getKey(), joined });
        }
    }

    private void onExport() {
        if (lastItinerary == null || lastItinerary.isEmpty()) return;
        JFileChooser chooser = new JFileChooser();
        chooser.setDialogTitle("Save itinerary as...");
        chooser.setSelectedFile(new File("itinerary.txt"));
        int r = chooser.showSaveDialog(this);
        if (r != JFileChooser.APPROVE_OPTION) return;
        File f = chooser.getSelectedFile();
        try (PrintWriter pw = new PrintWriter(new FileWriter(f))) {
            pw.println("Itinerary for " + cityField.getText().trim());
            pw.println("Generated on: " + new Date());
            pw.println();
            for (Map.Entry<Integer, List<String>> e : lastItinerary.entrySet()) {
                pw.println("Day " + e.getKey() + ":");
                for (String place : e.getValue()) pw.println(" - " + place);
                pw.println();
            }
            JOptionPane.showMessageDialog(this, "Exported to " + f.getAbsolutePath(), "Export success", JOptionPane.INFORMATION_MESSAGE);
        } catch (IOException ex) {
            JOptionPane.showMessageDialog(this, "Export failed: " + ex.getMessage(), "Export error", JOptionPane.ERROR_MESSAGE);
            ex.printStackTrace();
        }
    }

    public static void main(String[] args) {
        // Load JDBC driver (not strictly required for newer drivers but harmless)
        try { Class.forName("com.mysql.cj.jdbc.Driver"); } catch (ClassNotFoundException ignored) {}

        SwingUtilities.invokeLater(() -> {
            ItineraryGenerator app = new ItineraryGenerator();
            app.setVisible(true);
        });
    }
}
