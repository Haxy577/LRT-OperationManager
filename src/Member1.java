import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Member 1: Station management and directional platform registration
 * <p>
 * Member 1 owns station creation, search, retrieval, update, and controlled deletion. The same
 * station workspace includes compact platform registration and current-capacity maintenance.
 * Creating a station requires its unique code, name, barangay code with matching name, and
 * location. A new station starts inactive with revision 1 until both platforms have been registered.
 * The platform workflow records a unique reference, station, label, Northbound or Southbound
 * direction, positive registered capacity, activation, and revision 1. The interface offers only the
 * missing direction when completing a pair and rechecks uniqueness at save time. Activating a
 * station verifies that exactly one record exists for each direction. It does not require both to be
 * currently available when one platform is legitimately suspended.
 * </p>
 * <p>
 * Station search supports code, name, barangay, location, and activation. Selection loads saved
 * station values, both directional platform records and current capacities, and relevant
 * movement/count references read-only. Platform search within the station supports reference,
 * label, direction, and activation. No matches and multiple matches remain explicit and individually
 * selectable.
 * </p>
 * <p>
 * Ordinary edits protect the station's identity and preserve consistency in shared barangay names.
 * Platform station/direction attribution is protected once referenced. Inactivation preserves earlier
 * activity. Confirmed station deletion is limited to an erroneous record without platforms or counts;
 * platforms must be handled explicitly rather than cascade-deleted. Confirmed platform deletion
 * requires no calls and must not break an active station's required pair. Member 1 does not own
 * Station-call or gate-flow CRUD.
 * </p>
 *
 * @author John Paul Ong-Hay
 */
public class Member1 implements Application {

    private Field selectedStation;
    private Field selectedPlatform;

    public Member1() {
        selectedStation = null;
        selectedPlatform = null;
    }

    @Override
    public void menu() {
        while (true) {
            String[] options = {"Manage Stations", "Manage Platforms", "Generate Report", "Exit"};
            String prompt = "Choose which category you want to manage:";
            switch (Utils.displayMenu(prompt, options)) {
                case "Manage Stations" -> stationMenu();
                case "Manage Platforms" -> platformMenu();
                case "Generate Report" -> generateReport();
                default -> {return;}
            }
        }
    }

    private void generateReport() {
        List<Filter> mandatory = List.of(
                new Filter("c.arrat", "Start Date", "DATE", ">=", false, true),
                new Filter("c.arrat", "End Date", "DATE", "<", false, true)
        );

        List<Filter> optional = List.of(
                new Filter("s.stncode", "Station Code", "VARCHAR(8)", "=", false),
                new Filter("p.directn", "Direction", "VARCHAR(10)",
                        new String[]{"Northbound", "Southbound"}, "=", false),
                new Filter("arrivalcount", "Minimum Arrival Count", "INT UNSIGNED", ">=", true)
        );

        try (Connection c = Utils.getSqlConnection()) {
            List<Filter> filters = Utils.configureFilters(c, mandatory, optional);
            if (filters == null) return;

            Filter startDate = mandatory.get(0);
            Filter endDate = mandatory.get(1);
            Filter station = optional.get(0);
            Filter direction = optional.get(1);
            Filter minimum = optional.get(2);

            if (station.getValue() != null) {
                Field stationRef = new Field("stncode", "Station Code", "VARCHAR(8)");
                stationRef.setValue(station.getValue());
                if (!Utils.doesRecordExist(c, "station", stationRef)) {
                    Utils.displayInputError("NO_RECORD");
                    return;
                }
            }

            // A blank minimum means zero so inactive stations are retained.
            if (minimum.getValue() == null) minimum.setValue(0);

            java.sql.Date inclusiveEnd = (java.sql.Date) endDate.getValue();
            java.sql.Date inclusiveStart = (java.sql.Date) startDate.getValue();
            if (inclusiveStart.after(inclusiveEnd)) {
                Utils.displayError("Start Date cannot be after End Date.");
                return;
            }
            Field exclusiveEnd = new Field("enddate", "Exclusive End Date", "DATE");
            exclusiveEnd.setValue(java.sql.Date.valueOf(inclusiveEnd.toLocalDate().plusDays(1)));

            StringBuilder sql = new StringBuilder(
                    "SELECT s.stncode, s.stnname, " +
                    "COUNT(c.callno) AS arrivalcount, " +
                    "COUNT(DISTINCT c.trainno) AS distincttrains, " +
                    "COUNT(DISTINCT c.platno) AS distinctplatforms " +
                    "FROM station s " +
                    "LEFT JOIN `platform` p ON s.stncode = p.stncode ");

            if (direction.getValue() != null) sql.append("AND p.directn = ? ");

            sql.append("LEFT JOIN traincall c ON p.platno = c.platno ")
                    .append("AND c.arrat >= ? AND c.arrat < ? ");

            if (station.getValue() != null) sql.append("WHERE s.stncode = ? ");

            sql.append("GROUP BY s.stncode, s.stnname ")
                    .append("HAVING COUNT(c.callno) >= ? ")
                    .append("ORDER BY arrivalcount DESC, s.stncode ASC;");

            List<Field> parameters = new ArrayList<>();
            if (direction.getValue() != null) parameters.add(direction);
            parameters.add(startDate);
            parameters.add(exclusiveEnd);
            if (station.getValue() != null) parameters.add(station);
            parameters.add(minimum);

            try (PreparedStatement ps = Utils.prepareStatement(c, sql.toString(), parameters.toArray(new Field[0]));
                 ResultSet rs = ps.executeQuery()) {

                System.out.println("\n==============================================");
                System.out.println("REPORT 1: Train Arrivals by Station - John Paul Ong-Hay (Member 1)");
                System.out.println("Dates (inclusive): " + startDate.getValue() + " to " + inclusiveEnd);
                System.out.println("Date basis: Train arrival timestamp (ARRAT)");
                System.out.println("Station: " + (station.getValue() == null ? "All" : station.getValue()));
                System.out.println("Direction: " + (direction.getValue() == null ? "All" : direction.getValue()));
                System.out.println("Minimum Arrival Count: " + minimum.getValue());
                System.out.println("==============================================");

                if (!rs.isBeforeFirst()) {
                    System.out.println("No records found for the selected criteria.");
                } else {
                    Utils.displaySqlResult(rs);
                }
            }
        } catch (SQLException e) {
            Utils.displayDatabaseError(null, e);
        }
    }

    private void platformMenu() {
        while (true) {
            String prompt = "Which operation do you wish to do:";
            List<String> menu = new ArrayList<>(List.of(
                    "Create Platform", "Search Platform",
                    String.format("Edit %s", selectedPlatform != null ? selectedPlatform.getValue() : "Platform"),
                    String.format("Delete %s", selectedPlatform != null ? selectedPlatform.getValue() : "Platform")
            ));
            if (selectedPlatform != null) menu.add("Reset Selection");
            menu.add("Return");
            String choice = Utils.displayMenu(prompt, menu.toArray(new String[0]));
            if (choice.contains("Create")) createPlatform();
            else if (choice.contains("Search")) searchPlatform();
            else if (choice.contains("Edit")) updatePlatform();
            else if (choice.contains("Delete")) deletePlatform();
            else if (choice.contains("Reset Selection")) selectedPlatform = null;
            else return;
        }
    }

    private void deletePlatform() {
        if (selectedPlatform == null) {
            Utils.displayError("Please search for and select a platform first.");
            return;
        }

        Field ref = new Field("platno", "Platform Reference", "VARCHAR(12)");
        ref.setValue(selectedPlatform.getValue());

        try (Connection c = Utils.getSqlConnection()) {
            c.setAutoCommit(false);

            if (!Utils.doesRecordExist(c, "platform", ref)) {
                Utils.displayInputError("NO_RECORD");
                selectedPlatform = null;
                return;
            }

            String sql =
                    "SELECT p.platno, p.stncode, p.platname, p.directn, " +
                    "p.capacity, IF(p.active = 1, 'Active', 'Inactive') AS active, " +
                    "IF(s.active = 1, 'Active', 'Inactive') AS stationstatus, " +
                    "s.active AS stationactive " +
                    "FROM `platform` p " +
                    "JOIN station s ON p.stncode = s.stncode " +
                    "WHERE p.platno = ?";

            int stationActive;
            try (PreparedStatement ps = Utils.prepareStatement(c, sql, new Field[]{ref});
                ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) {
                    Utils.displayInputError("NO_RECORD");
                    selectedPlatform = null;
                    return;
                }
                stationActive = rs.getInt("stationactive");
            }

            if (Utils.doesRecordExist(c, "traincall", ref)) {
                Utils.displayError("Failed to delete record because it has existing train calls!");
                return;
            }
            if (stationActive == 1) {
                Utils.displayError("Failed to delete record because its station is still active!");
                return;
            }

            try (PreparedStatement ps = Utils.prepareStatement(c, sql, new Field[]{ref})) {
                Utils.displaySqlResult(ps.executeQuery());
            }

            String confirm = Utils.displayMenu(
                    "Are you sure you want to delete this record?", new String[]{"Yes", "No"});
            if (confirm.equalsIgnoreCase("No")) return;

            if (Utils.safeDeleteRecord(c, "platform", null, ref)) {
                c.commit();
                selectedPlatform = null;
                Utils.displaySuccess(String.format("%s has been successfully deleted!", ref.getValue()));
            } else {
                c.rollback();
            }

        } catch (SQLException e) {
            Utils.displayDatabaseError(null, e);
        }
    }

    private void updatePlatform() {
        if (selectedPlatform == null) {
            Utils.displayError("Please search for and select a platform first.");
            return;
        }

        Map<String, Field> fields = new LinkedHashMap<>();

        // Add modifiable fields
        fields.put("Platform Name", new Field("platname", "Platform Name", "VARCHAR(50)"));
        fields.put("Capacity", new Field("capacity", "Capacity", "INT UNSIGNED"));
        fields.put("Active", new Field("active", "Active", "TINYINT"));

        // Add fields for search/conditions
        fields.put("Revision", new Field("revno", "Revision", "INT UNSIGNED"));
        fields.put("Platform Reference", new Field("platno", "Platform Reference", "VARCHAR(12)"));
        fields.put("Station Code", new Field("stncode", "Station Code", "VARCHAR(8)"));
        fields.put("Direction", new Field("directn", "Direction", "VARCHAR(10)"));

        try (Connection c = Utils.getSqlConnection()) {

            // Get the platform record to be updated
            Field ref = fields.get("Platform Reference");

            if (selectedPlatform == null) {
                while (true) {
                    Utils.updateValue(ref);

                    if (ref.getValue() == null) return;

                    if (Utils.doesRecordExist(c, "platform", ref)) break;

                    Utils.displayInputError("NO_RECORD");
                }
            } else {
                ref.setValue(selectedPlatform.getValue());
            }

            // Retrieve and store the original values
            final String selectSql =
                    "SELECT p.platno, p.stncode, p.platname, p.directn, " +
                    "p.capacity, p.active, p.revno " +
                    "FROM `platform` p " +
                    "WHERE p.platno = ?";

            Map<String, Object> originalValues =
                    Utils.loadValues(c, selectSql, ref, fields);

            while (true) {
                List<Field> active = new ArrayList<>();
                active.add(fields.get("Platform Name"));
                active.add(fields.get("Capacity"));
                active.add(fields.get("Active"));

                List<String> menu = Utils.createModifiableMenu(active);
                String prompt = "Modify every field, then choose 'Confirm' afterwards:";
                String choice = Utils.displayMenu(prompt, menu.toArray(new String[0]));

                switch (choice) {
                    case "Return" -> {
                        return;
                    }

                    case "Reset" -> {
                        for (String k : fields.keySet()) {
                            fields.get(k).setValue(originalValues.get(k));
                        }
                    }

                    case "Confirm" -> {
                        if (!Utils.checkAllFields(active)) continue;

                        savePlatformUpdate(c, fields);
                        return;
                    }

                    default -> {
                        String key = choice.substring(0, choice.indexOf("->"))
                                   .replaceAll("\u001b\\[[;\\d]*m", "") // remove ANSI color codes
                                   .replace("*", "")                    // remove required asterisk
                                   .trim();
                        handlePlatformInput(c, fields.get(key), fields.get("Station Code"), ref);
                    }
                }
            }

        } catch (SQLException e) {
            Utils.displayDatabaseError(null, e);
        }
    }

    private boolean savePlatformUpdate(Connection c, Map<String, Field> fields) {
        String updateSql = "UPDATE `platform` SET platname = ?, capacity = ?, active = ?, " +
                           "revno = revno + 1 WHERE revno = ? AND platno = ?";

        Field ref = fields.get("Platform Reference");

        try {
            c.setAutoCommit(false);

            List<Field> values = List.of(
                    fields.get("Platform Name"),
                    fields.get("Capacity"),
                    fields.get("Active"),
                    fields.get("Revision"),
                    ref
            );

            boolean main = Utils.modifyTable(c, updateSql, values);

            if (main) {
                c.commit();

                Utils.displaySuccess(
                        String.format("%s has been successfully updated!", ref.getValue())
                );

                return true;
            } else {
                c.rollback();
                return false;
            }

        } catch (SQLException e) {
            try {
                c.rollback();
            } catch (SQLException rollbackError) {
                rollbackError.printStackTrace();
            }

            Utils.displayDatabaseError(null, e);
            return false;
        }
    }

    private void searchPlatform() {
        List<Filter> filters = new ArrayList<Filter>();
        String stationCode;
        String sql = "";

        System.out.println("Search through: ");
        System.out.println("  [1] All platforms in all stations");
        System.out.println("  [2] Platforms in current selected station");
        int choice = Utils.getIntInput(2);
        switch (choice) {
            case 1 -> {
                Filter stnCode = new Filter("p.stncode", "Station Code", "VARCHAR(8)", "LIKE", false);
                filters = List.of(
                        new Filter("p.platno", "Platform Reference", "VARCHAR(12)", "LIKE", false),
                        new Filter("p.platname", "Platform Name", "VARCHAR(50)", "LIKE", false),
                        new Filter("p.directn", "Direction", "VARCHAR(10)", new String[]{"Northbound", "Southbound"}, "LIKE", false),
                        new Filter("p.active", "Platform Activation", "TINYINT", new String[]{"1", "0"}, "=", false),
                        stnCode
                );  
                sql = "SELECT ROW_NUMBER() OVER (ORDER BY p.platno ASC) AS row_num, " +
                    "p.platno, p.stncode, s.stnname, p.platname, p.directn, " +
                    "p.capacity, IF(p.active = 1, 'Active', 'Inactive') AS active " +
                    "FROM `platform` p " +
                    "JOIN station s ON p.stncode = s.stncode ";
            }
            case 2 -> {
                if (selectedStation == null) {
                    Utils.displayError("Please search for and select a station first.");
                    return;
                }
                stationCode = selectedStation.getValue().toString().replace("'", "''");
                filters = List.of(
                        new Filter("p.platno", "Platform Reference", "VARCHAR(12)", "LIKE", false),
                        new Filter("p.platname", "Platform Name", "VARCHAR(50)", "LIKE", false),
                        new Filter("p.directn", "Direction", "VARCHAR(10)", new String[]{"Northbound", "Southbound"}, "=", false),
                        new Filter("p.active", "Platform Activation Status", "TINYINT", new String[]{"1", "0"}, "=", false)
                );
                sql = "SELECT ROW_NUMBER() OVER (ORDER BY p.platno ASC) AS row_num, " +
                    "p.platno, p.stncode, s.stnname, p.platname, p.directn, " +
                    "p.capacity, IF(p.active = 1, 'Active', 'Inactive') AS active " +
                    "FROM `platform` p " +
                    "JOIN station s ON p.stncode = s.stncode " +
                    "WHERE p.stncode = '" + stationCode + "' ";
            }
        }    

        String tail = "ORDER BY p.stncode ASC, p.directn ASC, p.platno ASC;";

        

        try (Connection c = Utils.getSqlConnection()) {
            ResultSet res = Utils.sqlSearch(c, sql, null, tail, null, filters);

            Field identifier = new Field("p.platno", "Platform Reference", "VARCHAR(12)");
            Utils.retrieveRecordMenu(res, identifier);

            selectedPlatform = identifier.getValue() == null ? null : identifier;

        } catch (SQLException e) {
            Utils.displayDatabaseError(null, e);
        }
    }
    
    private void createPlatform() {
        ArrayList<Field> fields = new ArrayList<>();
        fields.add(new Field("platno", "Platform Code", "VARCHAR(12)", true));
        fields.add(new Field("stncode", "Station Code", "VARCHAR(8)", true));
        fields.add(new Field("platname", "Platform Name", "VARCHAR(80)", true));
        fields.add(new Field("capacity", "Capacity", "UNSIGNED INT", true));
        fields.add(new Field("active", "Active", "TINYINT", true));

        try (Connection c = Utils.getSqlConnection()) {
            while (true) {
                List<Field> active = new ArrayList<>();
                active.add(fields.get(fields.indexOf(Field.searchByName("stncode", fields))));
                active.add(fields.get(fields.indexOf(Field.searchByName("platname", fields))));
                active.add(fields.get(fields.indexOf(Field.searchByName("capacity", fields))));
                active.add(fields.get(fields.indexOf(Field.searchByName("active", fields))));

                List<String> menu = Utils.createModifiableMenu(active);
                String prompt = "Modify every field, then choose 'Confirm' afterwards:";
                String choice = Utils.displayMenu(prompt, menu.toArray(new String[0]));

                switch (choice) {
                    case "Return" -> {return;}
                    case "Reset" -> {for (Field f : active) f.setValue(null);}
                    case "Confirm" -> {
                        if (!Utils.checkAllFields(active)) continue;
                        if (doesPlatformNameExist(c, fields.get(1), fields.get(2), fields.get(0))) {
                            Utils.displayInputError("IDENTIFIER");
                            continue;
                        }

                        getNorthOrSouth(c, fields, fields.get(1));
                        return;
                    }
                    default -> {
                        String key = choice.substring(0, choice.indexOf("->"))
                                   .replaceAll("\u001b\\[[;\\d]*m", "") // remove ANSI color codes
                                   .replace("*", "")                    // remove required asterisk
                                   .trim();
                        handlePlatformInput(c, Field.searchByLabel(key, fields), fields.get(1), fields.get(0));
                    }
                }
            }
        } catch (SQLException e) {Utils.displayDatabaseError(null, e);}
    }

    private void handlePlatformInput(Connection c, Field field, Field stationCode, Field platformRef) {
        switch (field.getName()) {
            case "platno" -> {
                while (true) {
                    Utils.updateValue(field);
                    if (field.getValue() == null) return;
                    if (!Utils.doesRecordExist(c, "platform", field)) break;
                    Utils.displayInputError("IDENTIFIER");
                }
            }
            case "stncode" -> {
                String sql = "SELECT ROW_NUMBER() OVER (ORDER BY s.stncode ASC) AS row_num, " +
                             "s.stncode AS Station_Code, s.stnname AS Station_Name, " +
                             "IF(s.active = 1, 'Active', 'Inactive') AS Active, " +

                             "(SELECT IF(EXISTS(SELECT 1 FROM `platform` p " +
                             "WHERE p.stncode = s.stncode AND p.directn = 'Northbound'), " +
                             "'Existing', 'Not Existing')) AS NB_Platform, " +

                             "(SELECT IF(EXISTS(SELECT 1 FROM `platform` p " +
                             "WHERE p.stncode = s.stncode AND p.directn = 'Southbound'), " +
                             "'Existing', 'Not Existing')) AS SB_Platform " +

                             "FROM station s " +

                             "WHERE NOT EXISTS (" +
                                "SELECT 1 FROM `platform` p " +
                                "WHERE p.stncode = s.stncode AND p.directn = 'Northbound') " +
                             "OR NOT EXISTS (" +
                                "SELECT 1 FROM `platform` p " +
                                "WHERE p.stncode = s.stncode AND p.directn = 'Southbound');";

                try (ResultSet res = c.prepareStatement(sql).executeQuery()) {
                    Utils.retrieveRecordMenu(res, field);
                } catch (Exception e) {Utils.displayDatabaseError(null, e);}
            }
            case "platname" -> {
                while (true) {
                    Utils.updateValue(field);
                    if (field.getValue() == null) return;
                    if (stationCode.getValue() == null) return;
                    if (!doesPlatformNameExist(c, stationCode, field, platformRef)) break;
                    Utils.displayInputError("IDENTIFIER");
                }
            }
            case "active" -> {
                while (true) {
                    Utils.updateValue(field);
                    if (field.getValue() == null) return;
                    if (field.getValue().equals(1) || field.getValue().equals(0)) break;
                    Utils.displayInputError("1_0_ONLY");
                }
            }
            case "capacity" -> {
                while (true) {
                    Utils.updateValue(field);
                    if (field.getValue() == null) return;
                    if (((Number) field.getValue()).longValue() > 0) break;
                    Utils.displayInputError("SIGNED");
                }
            }
        }
    }

    private boolean doesPlatformNameExist(Connection c, Field stationCode, Field platformName, Field platformRef) {
        String sql = "SELECT 1 FROM `platform` WHERE stncode = ? AND platname = ";
        sql += "?";
        if (platformRef != null && platformRef.getValue() != null) sql += " AND platno <> ?";
        sql += " LIMIT 1";

        try (PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setObject(1, stationCode.getValue());
            ps.setObject(2, platformName.getValue());
            if (platformRef != null && platformRef.getValue() != null) {
                ps.setObject(3, platformRef.getValue());
            }
            return ps.executeQuery().next();
        } catch (SQLException e) {
            Utils.displayDatabaseError(null, e);
            return true;
        }
    }

    public void getNorthOrSouth(Connection c, ArrayList<Field> fields, Field ref) {
        fields.add(3, new Field("directn", "Direction", "VARCHAR(10)"));
        System.out.println("Choose a platform to create for this station:");

        int det = Utils.doesSouthAndNorthExist(c, ref);

        if (det == -1) {
            System.out.println("  [1] Northbound");
            System.out.println("  [2] Southbound");
            
            int choice = Utils.getIntInput(2);
            
            switch (choice) {
                case 1 -> {
                    fields.get(3).setValue("Northbound");
                    savePlatformRecord(c, fields);
                }
                case 2 -> {
                    fields.get(3).setValue("Southbound");
                    savePlatformRecord(c, fields);
                }
            }
        } else if (det == 3) {
            System.out.println("  [1] Southbound");
            int choice = Utils.getIntInput(1);
            fields.get(3).setValue("Southbound");
            savePlatformRecord(c, fields);
        } else if (det == 2) {
            System.out.println("  [1] Northbound");
            int choice = Utils.getIntInput(1);
            fields.get(3).setValue("Northbound");
            savePlatformRecord(c, fields);
        }
    }

    private void savePlatformRecord (Connection c, List<Field> fields) {
        final String sqlStation = "INSERT INTO platform (platno, stncode, platname, directn, capacity, active, revno) VALUES (?, ?, ?, ?, ?, ?, 1);";

        try {
            c.setAutoCommit(false);

            String stncode = (String) Field.searchByName("stncode", fields).getValue();
            String directn = (String) Field.searchByName("directn", fields).getValue();

            Field ref = Field.searchByName("platno", fields);
        
            String postfix = "Northbound".equalsIgnoreCase(directn) ? "NB": "SB";
            ref.setValue(String.format("%s" + "-%s", stncode, postfix));

            String sqlCheck =
                "SELECT COUNT(*) FROM `platform` WHERE stncode = ? AND directn = ?";

            try (PreparedStatement ps = c.prepareStatement(sqlCheck)) {
                ps.setObject(1, stncode);
                ps.setObject(2, directn);

                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next() && rs.getInt(1) > 0) {
                        c.rollback();
                        System.out.println("A platform with this direction already exists for this station.");
                        return;
                    }
                }
            }

            boolean main = Utils.modifyTable(c, sqlStation, fields);

            if (main) {
                c.commit();
                Utils.displaySuccess(String.format("%s has been successfully created!", Field.searchByName("platno", fields).getValue()));
            }
            else c.rollback();
        } catch (SQLException e) {
            try { c.rollback(); } catch (SQLException rollbackError) { rollbackError.printStackTrace(); }
            Utils.displayDatabaseError(null, e);
        }
    }

    private void stationMenu() {
        while (true) {
            String prompt = "Which operation do you wish to do:";
            List<String> menu = new ArrayList<>(List.of(
                    "Create Station", "Search Station",
                    String.format("Edit %s", selectedStation != null ? selectedStation.getValue() : "Station"),
                    String.format("Delete %s", selectedStation != null ? selectedStation.getValue() : "Station")
            ));
            if (selectedStation != null) menu.add("Reset Selection");
            menu.add("Return");
            String choice = Utils.displayMenu(prompt, menu.toArray(new String[0]));
            if (choice.contains("Create")) createStation();
            else if (choice.contains("Search")) searchStation();
            else if (choice.contains("Edit")) updateStation();
            else if (choice.contains("Delete")) deleteStation();
            else if (choice.contains("Reset Selection")) {
                selectedStation = null;
                selectedPlatform = null;
            }
            else return;
        }
    }

    private void createStation() {
        ArrayList<Field> fields = new ArrayList<>();
        fields.add(new Field("stncode", "Station Code", "VARCHAR(8)", true));
        fields.add(new Field("stnname", "Station Name", "VARCHAR(100)", true));
        fields.add(new Field("brgycode", "Barangay Code", "VARCHAR(8)", true));
        fields.add(new Field("address", "Address", "VARCHAR(180)", true));

        try (Connection c = Utils.getSqlConnection()) {
            while (true) {
                List<Field> active = new ArrayList<>();
                active.add(fields.get(fields.indexOf(Field.searchByName("stnname", fields))));
                active.add(fields.get(fields.indexOf(Field.searchByName("brgycode", fields))));
                active.add(fields.get(fields.indexOf(Field.searchByName("address", fields))));

                List<String> menu = Utils.createModifiableMenu(active);
                String prompt = "Modify every field, then choose 'Confirm' afterwards:";
                String choice = Utils.displayMenu(prompt, menu.toArray(new String[0]));

                switch (choice) {
                    case "Return" -> {return;}
                    case "Reset" -> {for (Field f : active) f.setValue(null);}
                    case "Confirm" -> {
                        if (!Utils.checkAllFields(active)) continue;
                        saveStationRecord(c, fields);
                        return;
                    }
                    default -> {
                        String key = choice.substring(0, choice.indexOf("->"))
                                   .replaceAll("\u001b\\[[;\\d]*m", "") // remove ANSI color codes
                                   .replace("*", "")                    // remove required asterisk
                                   .trim();
                        handleStationInput(c, Field.searchByLabel(key, fields), null);
                    }
                }
            }
        } catch (SQLException e) {Utils.displayDatabaseError(null, e);}
    }

    private void handleStationInput(Connection c, Field field, Field stationRef) {
        switch (field.getName()) {
            case "stncode" -> {
                while (true) {
                    Utils.updateValue(field);
                    if (field.getValue() == null) return;
                    if (!Utils.doesRecordExist(c, "station", field)) break;
                    Utils.displayInputError("IDENTIFIER");
                }
            }
            case "brgycode" -> {
                while (true) {
                    Utils.updateValue(field);
                    if (field.getValue() == null) return;
                    if (Utils.doesRecordExist(c, "refbarangay", field)) break;
                    Utils.displayInputError("NO_RECORD");
                }
            }
            case "active" -> {
                while (true) {
                    Utils.updateValue(field);
                    if (field.getValue() == null) return;
                    if (!field.getValue().equals(1) && !field.getValue().equals(0)) {
                        Utils.displayInputError("1_0_ONLY");
                        continue;
                    }
                    if (field.getValue().equals(1) && Utils.doesSouthAndNorthExist(c, stationRef) != 1) {
                        Utils.displayInputError("S/N_PLATFORM");
                        continue;
                    }
                    break;
                }
            }
            case "stnname", "address" -> Utils.updateValue(field);
        }
    }

    private void saveStationRecord (Connection c, List<Field> fields) {
        final String sqlStation = "INSERT INTO station (stncode, stnname, brgycode, address, active, revno) VALUES (?, ?, ?, ?, 0, 1);";

        try {
            c.setAutoCommit(false);

            Field ref = Field.searchByName("stncode", fields);
            Utils.getNextReference("station", ref, "ST", 5);


            boolean main = Utils.modifyTable(c, sqlStation, fields);

            if (main) {
                c.commit();
                Utils.displaySuccess(String.format("%s has been successfully created!", Field.searchByName("stncode", fields).getValue()));
            }
            else c.rollback();
        } catch (SQLException e) {
            try { c.rollback(); } catch (SQLException rollbackError) { rollbackError.printStackTrace(); }
            Utils.displayDatabaseError(null, e);
        }
    }

    
    
    private void searchStation() {
        String sql = "SELECT ROW_NUMBER() OVER (ORDER BY s.stnname ASC, s.stncode ASC) AS row_num, " +
                    "s.stncode, s.stnname, s.brgycode, b.brgyname, " +
                    "s.address, " +
                    "IF(s.active = 1, 'Active', 'Inactive') AS active " +
                    "FROM station s " +
                    "JOIN refbarangay b ON s.brgycode = b.brgycode ";

        String tail = "ORDER BY s.stnname ASC, s.stncode ASC;";

        List<Filter> filters = List.of(
            new Filter("s.stncode", "Station Code", "VARCHAR(8)", "LIKE", false),
            new Filter("s.stnname", "Station Name", "VARCHAR(100)", "LIKE", false),
            new Filter("s.brgycode", "Barangay Code", "VARCHAR(8)", "LIKE", false),
            new Filter("s.address", "Address", "VARCHAR(180)", "LIKE", false),
            new Filter("s.active", "Active", "TINYINT", new String[]{"1", "0"}, "=", false)
        );

        try (Connection c = Utils.getSqlConnection()) {
            ResultSet res = Utils.sqlSearch(c, sql, null, tail, null, filters);

            Field identifier = new Field("s.stncode", "Station Code", "VARCHAR(8)");
            Utils.retrieveRecordMenu(res, identifier);

            selectedStation = identifier.getValue() == null ? null : identifier;
            selectedPlatform = null;

            if (selectedStation != null) {
                // Display selected station details
                String stationSql = "SELECT s.stncode, s.stnname, s.brgycode, b.brgyname, " +
                                    "s.address, IF(s.active = 1, 'Active', 'Inactive') AS active, " +
                                    "(SELECT COUNT(*) FROM gateflow g WHERE g.stncode = s.stncode) AS RecordedIntervals " +
                                    "FROM station s " +
                                    "JOIN refbarangay b ON s.brgycode = b.brgycode " +
                                    "WHERE s.stncode = ?";

                try (PreparedStatement ps = Utils.prepareStatement(c, stationSql, new Field[]{selectedStation})) {
                    ResultSet station = ps.executeQuery();

                    if (station.next()) {
                        System.out.println("\nSelected Station Details:");
                        System.out.println("----------------------------------------");
                        System.out.println("Station Code : " + station.getString("stncode"));
                        System.out.println("Station Name : " + station.getString("stnname"));
                        System.out.println("Barangay     : " + station.getString("brgyname") +
                                        " (" + station.getString("brgycode") + ")");
                        System.out.println("Location     : " + station.getString("address"));
                        System.out.println("Activation   : " + station.getString("active"));
                        System.out.println("Recorded Gate Intervals : " + station.getInt("RecordedIntervals"));
                        System.out.println("----------------------------------------");
                    }
                }

                // Display registered platforms
                String platformSql = "SELECT platno, stncode, platname, directn, capacity, " +
                                    "IF(active = 1, 'Active', 'Inactive') AS active " +
                                    "FROM `platform` WHERE stncode = ? " +
                                    "ORDER BY directn ASC, platno ASC";

                try (PreparedStatement ps = Utils.prepareStatement(c, platformSql, new Field[]{selectedStation})) {
                    System.out.println("\nRegistered Platforms:");
                    ResultSet platforms = ps.executeQuery();

                    if (!platforms.isBeforeFirst()) {
                        System.out.println("No platforms registered for this station.");
                        System.out.println();
                    } else {
                        Utils.displaySqlResult(platforms);
                    }
                }
            }

        } catch (SQLException e) {
            Utils.displayDatabaseError(null, e);
        }
    }

    private void updateStation() {
        Map<String, Field> fields = new LinkedHashMap<>();
        // Add modifiable fields
        fields.put("Station Name", new Field("stnname", "Station Name", "VARCHAR(100)"));
        fields.put("Barangay Code", new Field("brgycode", "Barangay Code", "VARCHAR(8)"));
        fields.put("Address", new Field("address", "Address", "VARCHAR(180)"));
        fields.put("Active", new Field("active", "Active", "TINYINT"));

        // add fields for search/conditions
        fields.put("Revision", new Field("revno", "Revision", "INT UNSIGNED"));
        fields.put("Station Code", new Field("stncode", "Station Code", "VARCHAR(8)"));

        try (Connection c = Utils.getSqlConnection()) {
            // get the record to be updated
            Field ref = fields.get("Station Code");
            if (selectedStation == null) {
                while (true) {
                    Utils.updateValue(ref);
                    if (ref.getValue() == null) return;
                    if (Utils.doesRecordExist(c, "station", ref)) break;
                    Utils.displayInputError("NO_RECORD");
                }
            } else ref.setValue(selectedStation.getValue());

            // Retrieve and store the original values
            final String selectSql = "SELECT s.stncode, s.stnname, s.brgycode, s.address, s.active, s.revno " +
                    "FROM station s " +
                    "WHERE s.stncode = ? ";
            Map<String, Object> originalValues = Utils.loadValues(c, selectSql, ref, fields);

            while (true) {
                List<Field> active = new ArrayList<>();
                active.add(fields.get("Station Name"));
                active.add(fields.get("Barangay Code"));
                active.add(fields.get("Address"));
                active.add(fields.get("Active"));

                List<String> menu = Utils.createModifiableMenu(active);
                String prompt = "Modify every field, then choose 'Confirm' afterwards:";
                String choice = Utils.displayMenu(prompt, menu.toArray(new String[0]));


                switch (choice) {
                    case "Return" -> {return;}
                    case "Reset" -> {for (String k : fields.keySet()) fields.get(k).setValue(originalValues.get(k));}
                    case "Confirm" -> {
                        if (!Utils.checkAllFields(active)) continue;
                        saveStationUpdate(c, fields);
                        return;
                    }
                    default -> {
                        String key = choice.substring(0, choice.indexOf("->"))
                                   .replaceAll("\u001b\\[[;\\d]*m", "") // remove ANSI color codes
                                   .replace("*", "")                    // remove required asterisk
                                   .trim();
                        handleStationInput(c, fields.get(key), ref);
                    }
                }
            }
        } catch (SQLException e) {Utils.displayDatabaseError(null, e);}
    }

    private boolean saveStationUpdate(Connection c, Map<String, Field> fields) {
        String mainUpdate = "UPDATE station SET stnname = ?, brgycode = ?, address = ?, active = ?, revno = revno + 1 WHERE revno = ? AND stncode = ?";
        Field ref = fields.get("Station Code");
        try {
            c.setAutoCommit(false);
            List<Field> mainValues = List.of(fields.get("Station Name"), fields.get("Barangay Code"), fields.get("Address"), fields.get("Active"), fields.get("Revision"), ref);
            boolean main = Utils.modifyTable(c, mainUpdate, mainValues);

            if (main) {
                c.commit();
                Utils.displaySuccess(String.format("%s has been successfully updated!", ref.getValue()));
                return true;
            }
            else c.rollback();
            return false;
        } catch (SQLException e) {
            try { c.rollback(); } catch (SQLException rollbackError) { rollbackError.printStackTrace(); }
            Utils.displayDatabaseError(null, e);
        }
        return false;
    }

    private void deleteStation() {
        String prompt = "Input the Station Code of the record you wish to delete (blank to return): ";
        Field ref = new Field("stncode", "Station Code", "VARCHAR(8)");

        try (Connection c = Utils.getSqlConnection()) {
            c.setAutoCommit(false);
            while (true) {
                if (selectedStation == null) {
                    Object choice = Utils.getInput(prompt, ref.getType());
                    if (choice == null) return;
                    ref.setValue(choice);
                } else ref.setValue(selectedStation.getValue());

                if (!Utils.doesRecordExist(c, "station", ref)) {
                    Utils.displayInputError("NO_RECORD");
                    if (selectedStation != null) {
                        selectedStation = null;
                        selectedPlatform = null;
                    }
                    continue;
                }

                // show the record to be deleted
                String sql = "SELECT * FROM station WHERE stncode = ?;";

                try (PreparedStatement ps = Utils.prepareStatement(c, sql, new Field[]{ref})) {
                    Utils.displaySqlResult(ps.executeQuery());
                }

                // confirm if the user wants to delete the record
                String[] choices = {"Yes", "No"};
                String confirm = Utils.displayMenu("Are you sure you want to delete this record?", choices);
                if (confirm.equalsIgnoreCase("No")) return;

                boolean main = false;

                if (!Utils.doesRecordExist(c, "gateflow", ref) && !Utils.doesRecordExist(c, "platform", ref)) {
                    main = Utils.safeDeleteRecord(c, "station", null, ref);
                } else {
                    Utils.displayError("Failed to delete record because it has already has counts or platforms or both!");
                }

                if (main) {
                    c.commit();
                    selectedStation = null;
                    selectedPlatform = null;
                    Utils.displaySuccess(String.format("%s has been successfully deleted!", ref.getValue()));
                    return;
                } else c.rollback();
            }
        } catch (SQLException e) {Utils.displayDatabaseError(null, e);}
    }
}
