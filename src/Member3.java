import java.sql.*;
import java.util.*;

/**
 * Member 3: Train-call management
 * <p>
 * Member 3 owns arrival creation, search, retrieval, departure recording, update, and controlled
 * deletion. The operator selects an active train and station, and the corresponding eligible
 * Northbound or Southbound platform, using meaningful references and labels. The interface
 * displays current platform capacity as register information, never as a measured headcount or
 * available-space calculation.
 * </p>
 * <p>
 * Creating a call requires the issued reference and actual arrival time. State begins Arrived,
 * departure is blank, and revision begins at 1. Search supports call reference, train, station,
 * platform, direction, state, and arrival date range. Selection loads the saved values and register
 * context; repeated visits remain distinct.
 * </p>
 * <p>
 * Departure loads the existing call and records the actual timestamp and Departed state. The
 * program rechecks revision and surrounding train/platform visits under coordinated saving.
 * Ordinary edits protect call identity and train/platform attribution. Timestamp corrections cannot
 * create incompatible visit intervals. Deletion requires confirmation and is limited to an erroneous,
 * unfinished call that did not represent a valid arrival; real departed visits are retained. A false
 * record requiring exceptional correction is not removed through an unrestricted delete option.
 * </p>
 *
 * @author Patrick Ang Ngo Ching
 */
public class Member3 implements Application {

    private Field selected;

    public Member3() {
        selected = null;
    }
    
    @Override
    public void menu() {
        while (true) {
            String callLabel = (selected != null) ? selected.getValue().toString() : "Train Call";
            List<String> options = new ArrayList<>();
            options.add("Create Train Call");
            options.add("Search Train Call");
            options.add("Record Departure" + (selected != null ? " for " + callLabel : ""));
            options.add("Edit " + callLabel);
            options.add("Delete " + callLabel);
            if (selected != null) {
                options.add("View " + callLabel + " Details");
                options.add("Reset Selection");
            }
            options.add("Generate Report 3");
            options.add("Exit");

            String choice = Utils.displayMenu("Select Option: ", options.toArray(new String[0]));

            if (choice.startsWith("Create")) {
                createTrainCall();
            } else if (choice.startsWith("Search")) {
                searchTrainCall();
            } else if (choice.startsWith("Record Departure")) {
                recordDeparture();
            } else if (choice.startsWith("Edit")) {
                editTrainCall();
            } else if (choice.startsWith("Delete")) {
                deleteTrainCall();
            } else if (choice.startsWith("View")) {
                displaySelectedCall();
            } else if (choice.equals("Reset Selection")) {
                selected = null;
            } else if (choice.startsWith("Generate Report 3")) {
                generateReport3();
            } else {
                selected = null;
                return;
            }
        }
    }

    private void createTrainCall() {
        List<Field> fields = new ArrayList<>();
        // fields.add(new Field("callno", "Call Reference", "VARCHAR(16)", true));
        fields.add(new Field("trainno", "Train Reference", "VARCHAR(12)", true));
        fields.add(new Field("platno", "Platform Reference", "VARCHAR(12)", true));
        fields.add(new Field("arrat", "Arrival Time", "DATETIME PAST", true));
        fields.add(new Field("remarks", "Remarks", "VARCHAR(255)", false));
        try (Connection c = Utils.getSqlConnection()) {
            while (true) {
                List<String> options = Utils.createModifiableMenu(fields);
                int choice = Utils.getIntChoice("Modify Train Call details, then choose 'Confirm':", options.toArray(new String[0]));
                int totalFields = fields.size();

                if (choice == totalFields) {
                    for (Field f : fields)
                        f.setValue(null);
                } else if (choice == totalFields + 1) {
                    List<Field> requiredFields = List.of(fields.get(0), fields.get(1), fields.get(2));
                    if (!Utils.checkAllFields(requiredFields)) 
                        continue;

                    String trainno = fields.get(0).getValue().toString();       // trainno
                    String platno = fields.get(1).getValue().toString();        // platno
                    Timestamp arrat = toTimestamp(fields.get(2).getValue());    // arrat

                    c.setTransactionIsolation(Connection.TRANSACTION_READ_COMMITTED);
                    c.setAutoCommit(false);
                    try {
                        coordinateTrainAndPlatform(c, trainno, platno);
                        
                        if (!areRegistersActiveForArrival(c, trainno, platno) || 
                            hasScheduleConflict(c, null, trainno, platno, arrat, null)) {
                            c.rollback();
                            continue;
                        }

                        String generatedCallNo = generateNextCallNo(c, arrat);
                        Field callnoField = new Field("callno", "Call Reference", "VARCHAR(16)");
                        callnoField.setValue(generatedCallNo);
                        
                        Field depatField = new Field("depat", "Departure Time", "DATETIME PAST");
                        depatField.setValue(null);
                        Field statusField = new Field("status", "Status", "VARCHAR(15)");
                        statusField.setValue("Arrived");
                        Field revnoField = new Field("revno", "Revision", "INT");
                        revnoField.setValue(1);

                        List<Field> insertValues = List.of(
                            callnoField, fields.get(0), fields.get(1), fields.get(2), depatField, statusField, fields.get(3), revnoField
                        );

                        String sql = "INSERT INTO traincall (callno, trainno, platno, arrat, depat, status, remarks, revno) VALUES (?, ?, ?, ?, ?, ?, ?, ?);";
                        if (Utils.modifyTable(c, sql, insertValues)) {
                            c.commit();
                            Utils.displaySuccess("Train Call successfully created! Call Reference: " + generatedCallNo);
                            return;
                        } else {
                            c.rollback();
                        }
                    } catch (SQLException e) {
                        c.rollback();
                        Utils.displayDatabaseError(null, e);
                    } finally {
                        c.setAutoCommit(true);
                        c.setTransactionIsolation(Connection.TRANSACTION_REPEATABLE_READ);
                    }
                } else if (choice == totalFields + 2) {
                    return;
                } else {
                    Field selectedField = fields.get(choice);
                    handleTrainCallInput(c, selectedField);
                }
            }
        } catch (SQLException e) {
            Utils.displayDatabaseError(null, e);
        }
    }

    private void searchTrainCall() {
        String sql = "SELECT CAST(ROW_NUMBER() OVER (ORDER BY tc.arrat DESC, tc.callno ASC) AS CHAR(8)) AS row_num, " +
                     "tc.callno, tc.trainno, p.stncode, tc.platno, p.directn, tc.arrat, tc.depat, tc.status, " +
                     "LEFT(tc.remarks, 20) AS remarks, tc.revno " +
                     "FROM traincall tc JOIN platform p ON tc.platno = p.platno ";
        String tail = "ORDER BY tc.arrat DESC, tc.callno ASC;";

        Filter endDateFilter = new Filter("tc.arrat", "End Arrival Date", "DATE", "<", false);
        List<Filter> filters = List.of(
            new Filter("tc.callno", "Call Reference", "VARCHAR(16)", "LIKE", false),
            new Filter("tc.trainno", "Train Reference", "VARCHAR(12)",
                "SELECT ROW_NUMBER() OVER (ORDER BY trainno ASC) AS row_num, " +
                "trainno, LEFT(label, 35) AS label, traintyp, IF(active = 1, 'Active', 'Inactive') AS status " +
                "FROM train ORDER BY trainno ASC", "=", false),
            new Filter("p.stncode", "Station Code", "VARCHAR(8)",
                "SELECT ROW_NUMBER() OVER (ORDER BY s.stncode ASC) AS row_num, " +
                "s.stncode, LEFT(s.stnname, 15) AS stnname, LEFT(b.brgyname, 20) AS brgyname, LEFT(s.address, 55) AS address, IF(s.active = 1, 'Active', 'Inactive') AS status " +
                "FROM station s JOIN refbarangay b ON s.brgycode = b.brgycode " +
                "ORDER BY s.stncode ASC", "=", false),
            new Filter("tc.platno", "Platform Reference", "VARCHAR(12)",
                "SELECT ROW_NUMBER() OVER (ORDER BY p.stncode ASC, p.directn ASC, p.platno ASC) AS row_num, " +
                "p.platno, s.stncode, LEFT(s.stnname, 15) AS stnname, LEFT(p.platname, 32) AS platname, p.directn, p.capacity, " +
                "IF(p.active = 1, 'Active', 'Inactive') AS status " +
                "FROM platform p JOIN station s ON p.stncode = s.stncode " +
                "ORDER BY p.stncode ASC, p.directn ASC, p.platno ASC", "=", false),
            new Filter("p.directn", "Direction", "VARCHAR(15)", new String[]{"Northbound", "Southbound"}, "=", false),
            new Filter("tc.status", "State / Status", "VARCHAR(15)", new String[]{"Arrived", "Departed"}, "=", false),
            new Filter("tc.arrat", "Start Arrival Date", "DATE", ">=", false),
            endDateFilter
        );
        try (Connection c = Utils.getSqlConnection()) {
            List<Filter> configured = Utils.configureFilters(c, null, filters);
            if (configured == null) 
                return;

            if (endDateFilter.getValue() instanceof java.sql.Date endSqlDate) {
                endDateFilter.setValue(java.sql.Date.valueOf(endSqlDate.toLocalDate().plusDays(1)));
            }

            StringBuilder query = new StringBuilder(sql.trim());
            for (Filter f : configured) {
                Utils.appendClause(query, "WHERE", f);
            }
            query.append(" ").append(tail);

            try (PreparedStatement ps = Utils.prepareStatement(c, query.toString(), configured.toArray(new Field[0]));
                 ResultSet rs = ps.executeQuery()) {
                if (!rs.isBeforeFirst()) {
                    System.out.println("No matching train calls found.");
                    return;
                }
                Field pickedCall = new Field("callno", "Call Reference", "VARCHAR(16)");
                Utils.retrieveRecordMenu(rs, pickedCall);

                selected = (pickedCall.getValue() == null) ? null : pickedCall;
                if (selected != null) {
                    displaySelectedCall();
                }
            }
        } catch (SQLException e) {
            Utils.displayDatabaseError(null, e);
        }
    }

    private void displaySelectedCall() {
        if (selected == null) 
            return;

        String detailSql = "SELECT tc.callno, tc.trainno, LEFT(t.label, 25) AS train_label, t.traintyp, " +
                           "s.stncode, LEFT(s.stnname, 15) AS stnname, p.platno, LEFT(p.platname, 25) AS platname, p.directn, " +
                           "p.capacity AS registered_capacity_ref, tc.arrat, tc.depat, tc.status, LEFT(tc.remarks, 25) AS remarks, tc.revno " +
                           "FROM traincall tc " +
                           "JOIN train t ON tc.trainno = t.trainno " +
                           "JOIN platform p ON tc.platno = p.platno " +
                           "JOIN station s ON p.stncode = s.stncode " +
                           "WHERE tc.callno = ?;";

        try (Connection c = Utils.getSqlConnection()) {
            if (!Utils.doesRecordExist(c, "traincall", selected)) {
                Utils.displayDatabaseError("DELETE", null);
                selected = null;
                return;
            }
            try (PreparedStatement detailPs = Utils.prepareStatement(c, detailSql, new Field[]{selected});
                 ResultSet detailRes = detailPs.executeQuery()) {
                Utils.displaySqlResult(detailRes);
            }
        } catch (SQLException e) {
            Utils.displayDatabaseError(null, e);
        }
    }

    private void recordDeparture() {
        Map<String, Field> fields = createCallFields();

        try (Connection c = Utils.getSqlConnection()) {
            String sqlQuery1 = "SELECT * FROM traincall where callno = ?";
            Field identifierField = fields.get("Call Reference");

            if (selected == null) {
                while (true) {
                    Utils.updateValue(identifierField);
                    if (identifierField.getValue() == null) {
                        return;
                    } else if (Utils.doesRecordExist(c, "traincall", identifierField)) {
                        break;
                    }
                    Utils.displayInputError("NO_RECORD");
                }
            } else {
                identifierField.setValue(selected.getValue());
                if (!Utils.doesRecordExist(c, "traincall", identifierField)) {
                    Utils.displayDatabaseError("DELETE", null);
                    selected = null;
                    return;
                }
            }

            Map<String, Object> origAttributes = Utils.loadValues(c, sqlQuery1, identifierField, fields);
            if (origAttributes.isEmpty()) { 
                return;
            } else if (!"Arrived".equals(fields.get("Status").getValue())) {
                Utils.displayError("This train call has already departed.");
                return;
            }

            normalizeTimestamps(fields, origAttributes);

            System.out.println("Loaded Call -> Train: " + fields.get("Train Reference").getValue()
                    + " | Platform: " + fields.get("Platform Reference").getValue()
                    + " | Arrived: " + fields.get("Arrival Time").getValue());

            Field depatField = fields.get("Departure Time");
            List<Field> editableFields = List.of(depatField);
            
            while (true) {
                List<String> options = Utils.createModifiableMenu(editableFields);
                int choice = Utils.getIntChoice("Enter Departure Time, then choose 'Confirm':", options.toArray(new String[0]));

                if (choice == 0) { // departure Time
                    Utils.updateValue(depatField);
                } else if (choice == 1) { // reset
                    depatField.setValue(null);
                } else if (choice == 2) { // confirm
                    if (!Utils.checkAllFields(editableFields)) 
                        continue;

                    // validate depat is after arrat
                    if (!isValidTimeRange(fields.get("Arrival Time"), depatField))
                        continue;

                    String callno = identifierField.getValue().toString();
                    String trainno = fields.get("Train Reference").getValue().toString();
                    String platno = fields.get("Platform Reference").getValue().toString();
                    Timestamp arrat = toTimestamp(fields.get("Arrival Time").getValue());
                    Timestamp depat = toTimestamp(depatField.getValue());

                    c.setTransactionIsolation(Connection.TRANSACTION_READ_COMMITTED);
                    c.setAutoCommit(false);
                    try { 
                        coordinateTrainAndPlatform(c, trainno, platno);
                        
                        if (hasScheduleConflict(c, callno, trainno, platno, arrat, depat)) {
                            c.rollback();
                            continue;
                        }
                        Field statusField = fields.get("Status");
                        statusField.setValue("Departed");
                        Field revnoField = fields.get("Revision");

                        String updateSql = "UPDATE traincall SET depat = ?, status = ?, revno = revno + 1 WHERE callno = ? AND revno = ?";
                        if (Utils.modifyTable(c, updateSql, List.of(depatField, statusField, identifierField, revnoField))) {
                            c.commit();
                            Utils.displaySuccess("Departure successfully recorded!");
                            return;
                        } else {
                            c.rollback();
                            Utils.displayDatabaseError("REVISION", null);
                            return;
                        }
                    } catch (SQLException e) {
                        c.rollback();
                        Utils.displayDatabaseError(null, e);
                    } finally {
                        c.setAutoCommit(true);
                        c.setTransactionIsolation(Connection.TRANSACTION_REPEATABLE_READ);
                    }
                } else if (choice == 3) { // return
                    return;
                }
            }
        } catch (SQLException e) {
            Utils.displayDatabaseError(null, e);
        }
    }

    private void editTrainCall() {
        Map<String, Field> fields = createCallFields();

        try (Connection c = Utils.getSqlConnection()) {
            String sqlQuery1 = "SELECT * FROM traincall where callno = ?";
            Field identifierField = fields.get("Call Reference");

            if (selected == null) {
                while (true) {
                    Utils.updateValue(identifierField);
                    if (identifierField.getValue() == null) {
                        return;
                    } else if (Utils.doesRecordExist(c, "traincall", identifierField)) {
                        break;
                    }
                    Utils.displayInputError("NO_RECORD");
                }
            } else {
                identifierField.setValue(selected.getValue());
                if (!Utils.doesRecordExist(c, "traincall", identifierField)) {
                    Utils.displayDatabaseError("DELETE", null);
                    selected = null;
                    return;
                }
            }

            Map<String, Object> origAttributes = Utils.loadValues(c, sqlQuery1, identifierField, fields);
            if (origAttributes.isEmpty())
                return;

            normalizeTimestamps(fields, origAttributes);

            String currentStatus = (String) fields.get("Status").getValue();
            System.out.println("Editing Call -> " + identifierField.getValue()
                    + " | Train: " + fields.get("Train Reference").getValue()
                    + " | Platform: " + fields.get("Platform Reference").getValue()
                    + " | Status: " + currentStatus);
            
            Field arratField = fields.get("Arrival Time");
            Field depatField = fields.get("Departure Time");
            Field remarksField = fields.get("Remarks");
            Field revnoField = fields.get("Revision");
            List<Field> editableFields = new ArrayList<>();
            editableFields.add(arratField);
            if ("Departed".equals(currentStatus)) {
                editableFields.add(depatField);
            }
            editableFields.add(remarksField);
            
            while (true) {
                List<String> options = Utils.createModifiableMenu(editableFields);
                int choice = Utils.getIntChoice("Modify Train Call details, then choose 'Confirm':", options.toArray(new String[0]));
                int totalFields = editableFields.size();

                if (choice == totalFields) { // reset
                    for (Field f : editableFields) {
                        f.setValue(origAttributes.get(f.getLabel()));
                    }
                } else if (choice == totalFields + 1) { // confirm
                    // arrival time is always required
                    // departure time is required only if Departed
                    List<Field> requiredFields = new ArrayList<>();
                    requiredFields.add(arratField);
                    if ("Departed".equals(currentStatus)) {
                        requiredFields.add(depatField);
                    }
                    if (!Utils.checkAllFields(requiredFields)) 
                        continue;

                    // validate arrat and depat inputs if Departed
                    if (!isValidTimeRange(arratField, depatField)) {
                        continue;
                    }

                    String callno = identifierField.getValue().toString();
                    String trainno = fields.get("Train Reference").getValue().toString();
                    String platno = fields.get("Platform Reference").getValue().toString();
                    Timestamp arrat = toTimestamp(arratField.getValue());
                    Timestamp depat = toTimestamp(depatField.getValue());

                    c.setTransactionIsolation(Connection.TRANSACTION_READ_COMMITTED);
                    c.setAutoCommit(false);
                    try {
                        coordinateTrainAndPlatform(c, trainno, platno);
                        
                        if (hasScheduleConflict(c, callno, trainno, platno, arrat, depat)) {
                            c.rollback();
                            continue;
                        }

                        String sqlQuery2 = "UPDATE traincall SET arrat = ?, depat = ?, remarks = ?, revno = revno + 1 WHERE callno = ? AND revno = ?";
                        List<Field> updateValues = List.of(arratField, depatField, remarksField, identifierField, revnoField);

                        if (Utils.modifyTable(c, sqlQuery2, updateValues)) {
                            c.commit();
                            Utils.displaySuccess("Train Call successfully updated!");
                            return;
                        } else {
                            c.rollback();
                            Utils.displayDatabaseError("REVISION", null);
                            return;
                        }
                    } catch (SQLException e) {
                        c.rollback();
                        Utils.displayDatabaseError(null, e);
                    } finally {
                        c.setAutoCommit(true);
                        c.setTransactionIsolation(Connection.TRANSACTION_REPEATABLE_READ);
                    }
                } else if (choice == totalFields + 2) { // return
                    return;
                } else {
                    Field selectedField = editableFields.get(choice);
                    handleTrainCallInput(c, selectedField);
                }
            }
        } catch (SQLException e) {
            Utils.displayDatabaseError(null, e);
        }
    }

    private void deleteTrainCall() {
        Map<String, Field> fields = createCallFields();
        
        try (Connection c = Utils.getSqlConnection()) {
            String sqlQuery1 = "SELECT * FROM traincall where callno = ?";
            Field identifierField = fields.get("Call Reference");

            if (selected == null) {
                while (true) {
                    Utils.updateValue(identifierField);
                    if (identifierField.getValue() == null) {
                        return;
                    } else if (Utils.doesRecordExist(c, "traincall", identifierField)) {
                        break;
                    }
                    Utils.displayInputError("NO_RECORD");
                }
            } else {
                identifierField.setValue(selected.getValue());
                if (!Utils.doesRecordExist(c, "traincall", identifierField)) {
                    Utils.displayDatabaseError("DELETE", null);
                    selected = null;
                    return;
                }
            }

            Map<String, Object> origAttributes = Utils.loadValues(c, sqlQuery1, identifierField, fields);
            if (origAttributes.isEmpty()) { 
                return;
            } else if (!"Arrived".equals(fields.get("Status").getValue())) {
                Utils.displayError("This train call has already departed.");
                return;
            }

            normalizeTimestamps(fields, origAttributes);

            System.out.println("Loaded Call -> Train: " + fields.get("Train Reference").getValue()
                    + " | Platform: " + fields.get("Platform Reference").getValue()
                    + " | Arrived: " + fields.get("Arrival Time").getValue());

            String[] choices = {"Yes", "No"};
            String confirm = Utils.displayMenu("Confirm deletion ONLY if this unfinished call is an erroneous record and NOT a valid arrival. Delete record?", choices);
            if (confirm.equalsIgnoreCase("No")) {
                return;
            }

            Field revnoField = fields.get("Revision");
            String deleteSql = "DELETE FROM traincall WHERE callno = ? AND revno = ? AND status = 'Arrived' AND depat IS NULL;";

            c.setTransactionIsolation(Connection.TRANSACTION_READ_COMMITTED);
            c.setAutoCommit(false);
            try {
                if (Utils.modifyTable(c, deleteSql, List.of(identifierField, revnoField))) {
                    c.commit();
                    selected = null;
                    Utils.displaySuccess("Train Call successfully deleted!");
                } else {
                    c.rollback();
                    Utils.displayDatabaseError("REVISION", null);
                }
            } catch (SQLException e) {
                c.rollback();
                Utils.displayDatabaseError(null, e);
            } finally {
                c.setAutoCommit(true);
                c.setTransactionIsolation(Connection.TRANSACTION_REPEATABLE_READ);
            }
        } catch (SQLException e) {
            Utils.displayDatabaseError(null, e);
        }
    }

    private void generateReport3() {
        Filter startFilter = new Filter("tc.arrat", "Start Arrival Date", "DATE", ">=", false, true);
        Filter endFilter = new Filter("tc.arrat", "End Arrival Date", "DATE", "<", false, true);
        Filter stnFilter = new Filter("s.stncode", "Station Code", "VARCHAR(8)",
            "SELECT ROW_NUMBER() OVER (ORDER BY s.stncode ASC) AS row_num, " +
            "s.stncode, LEFT(s.stnname, 15) AS stnname, LEFT(b.brgyname, 20) AS brgyname, LEFT(s.address, 55) AS address, IF(s.active = 1, 'Active', 'Inactive') AS status " +
            "FROM station s JOIN refbarangay b ON s.brgycode = b.brgycode " +
            "ORDER BY s.stncode ASC", "=", false);
        Filter platFilter = new Filter("p.platno", "Platform Reference", "VARCHAR(12)",
            "SELECT ROW_NUMBER() OVER (ORDER BY p.stncode ASC, p.directn ASC, p.platno ASC) AS row_num, " +
            "p.platno, s.stncode, LEFT(s.stnname, 15) AS stnname, LEFT(p.platname, 32) AS platname, p.directn, p.capacity, " +
            "IF(p.active = 1, 'Active', 'Inactive') AS status " +
            "FROM platform p JOIN station s ON p.stncode = s.stncode " +
            "ORDER BY p.stncode ASC, p.directn ASC, p.platno ASC", "=", false);
        Filter dirFilter = new Filter("p.directn", "Direction", "VARCHAR(15)", new String[]{"Northbound", "Southbound"}, "=", false);
        Filter statusFilter = new Filter("tc.status", "State / Status", "VARCHAR(15)", new String[]{"Arrived", "Departed"}, "=", false);
        Filter minCountFilter = new Filter("COUNT(tc.callno)", "Minimum Call Count", "INT UNSIGNED", ">=", true);

        List<Filter> mandatory = List.of(startFilter, endFilter);
        List<Filter> optional = List.of(stnFilter, platFilter, dirFilter, statusFilter, minCountFilter);

        try (Connection c = Utils.getSqlConnection()) {
            List<Filter> configured = Utils.configureFilters(c, mandatory, optional);
            if (configured == null) 
                return;

            java.sql.Date startDate = (java.sql.Date) startFilter.getValue();
            java.sql.Date endDate = (java.sql.Date) endFilter.getValue();
            
            if (startDate.toLocalDate().isAfter(endDate.toLocalDate())) {
                Utils.displayError("Start date cannot follow end date.");
                return;
            }

            endFilter.setValue(java.sql.Date.valueOf(endDate.toLocalDate().plusDays(1)));

            StringBuilder query = new StringBuilder(
                "SELECT s.stncode, LEFT(s.stnname, 12) AS stnname, p.platno, LEFT(p.platname, 32) AS platname, p.directn, p.capacity, tc.status, " +
                "CAST(COUNT(tc.callno) AS CHAR(9)) AS callcount, CAST(COUNT(DISTINCT tc.trainno) AS CHAR(10)) AS traincount, " +
                "MIN(tc.arrat) AS earliestarrival, MAX(tc.depat) AS latestdeparture " +
                "FROM traincall tc " +
                "JOIN platform p ON tc.platno = p.platno " +
                "JOIN station s ON p.stncode = s.stncode " +
                "WHERE tc.arrat >= ? AND tc.arrat < ? "
            );

            for (Filter f : optional) {
                if (!f.isHaving()) Utils.appendClause(query, "WHERE", f);
            }
            query.append(" GROUP BY s.stncode, s.stnname, p.platno, p.platname, p.directn, p.capacity, tc.status ");
            if (minCountFilter.getValue() != null) {
                Utils.appendClause(query, "HAVING", minCountFilter);
            }
            query.append(" ORDER BY COUNT(tc.callno) DESC, s.stncode ASC, p.platno ASC, tc.status ASC;");

            System.out.println("\nREPORT 3: Train Calls by Platform and Current State by Member 3 - Patrick Ang Ngo Ching");
            System.out.println("Dates (inclusive): " + startDate + " to " + endDate + " | Date Basis: Actual Arrival Timestamp");
            System.out.println("Filters -> Station: " + (stnFilter.getValue() == null ? "ALL" : stnFilter.getValue()) +
                               " | Platform: " + (platFilter.getValue() == null ? "ALL" : platFilter.getValue()) +
                               " | Direction: " + (dirFilter.getValue() == null ? "ALL" : dirFilter.getValue()) +
                               " | State: " + (statusFilter.getValue() == null ? "ALL" : statusFilter.getValue()) +
                               " | Minimum Call Threshold: " + (minCountFilter.getValue() == null ? "0" : minCountFilter.getValue()));

            try (PreparedStatement ps = Utils.prepareStatement(c, query.toString(), configured.toArray(new Field[0]));
                 ResultSet rs = ps.executeQuery()) {
                if (!rs.isBeforeFirst()) {
                    System.out.println("No qualifying train calls found for the selected period and filters.");
                } else {
                    Utils.displaySqlResult(rs);
                    System.out.println("Note: Platform capacity is for reference only and does not show how many people are currently waiting.");
                }
            }
        } catch (SQLException e) {
            Utils.displayDatabaseError(null, e);
        }
    }


    // ---------------------------- HELPER FUNCTIONS --------------------------------

    private String generateNextCallNo(Connection c, Timestamp arrat) throws SQLException {
        String yearPrefix = String.format("%ty", arrat); // "25" for 2025, "26" for 2026, ...
        String prefix = "CL" + yearPrefix;

        String sql = "SELECT COALESCE(MAX(CAST(SUBSTRING(callno, 5) AS UNSIGNED)), 0) AS max_id " +
                     "FROM traincall WHERE callno LIKE ?;";
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, prefix + "%");
            try (ResultSet rs = ps.executeQuery()) {
                long nextNum = 1;
                if (rs.next()) {
                    nextNum = rs.getLong("max_id") + 1;
                }
                return String.format("%s%07d", prefix, nextNum);
            }
        }
    }
    
    private void handleTrainCallInput(Connection c, Field field) {
        switch (field.getName()) {
            case "trainno" -> {
                String sql = "SELECT ROW_NUMBER() OVER (ORDER BY trainno ASC) AS row_num, " +
                             "trainno, LEFT(label, 35) AS label, traintyp, IF(active = 1, 'Active', 'Inactive') AS eligibility " +
                             "FROM train WHERE active = 1 " +
                             "ORDER BY trainno ASC;"; 
                try (PreparedStatement ps = c.prepareStatement(sql);
                     ResultSet rs = ps.executeQuery()) {
                    if (!rs.isBeforeFirst()) {
                        Utils.displayError("No active trains are currently available.");
                        return;
                    }
                    Utils.retrieveRecordMenu(rs, field);
                } catch (SQLException e) {
                    Utils.displayDatabaseError(null, e);
                }
            }
            case "platno" -> {
                String sql = "SELECT ROW_NUMBER() OVER (ORDER BY s.stncode ASC, p.directn ASC) AS row_num, " +
                             "p.platno, s.stncode, LEFT(s.stnname, 15) AS stnname, LEFT(p.platname, 32) AS platname, p.directn, " +
                             "p.capacity AS registered_capacity_ref, 'Active' AS eligibility " +
                             "FROM platform p JOIN station s ON p.stncode = s.stncode " +
                             "WHERE p.active = 1 AND s.active = 1 " +
                            "ORDER BY s.stncode ASC, p.directn ASC, p.platno ASC;";
                try (PreparedStatement ps = c.prepareStatement(sql);
                     ResultSet rs = ps.executeQuery()) {
                    if (!rs.isBeforeFirst()) {
                        Utils.displayError("No active platforms at active stations are currently available.");
                        return;
                    }
                    Utils.retrieveRecordMenu(rs, field);
                } catch (SQLException e) {
                    Utils.displayDatabaseError(null, e);
                }
            }
            default -> Utils.updateValue(field);
        }
    }

    private void coordinateTrainAndPlatform(Connection c, String trainno, String platno) throws SQLException {
        // always lock train first, then platform, so concurrent operators wait in line
        try (PreparedStatement psTrain = c.prepareStatement("UPDATE train SET revno = revno WHERE trainno = ?;")) {
            psTrain.setString(1, trainno);
            psTrain.executeUpdate();
        }
        try (PreparedStatement psPlat = c.prepareStatement("UPDATE platform SET revno = revno WHERE platno = ?;")) {
            psPlat.setString(1, platno);
            psPlat.executeUpdate();
        }
    }

    private boolean areRegistersActiveForArrival(Connection c, String trainno, String platno) throws SQLException {
        // check if the train is active
        String trainSql = "SELECT active FROM train WHERE trainno = ?;";
        try (PreparedStatement ps = c.prepareStatement(trainSql)) {
            ps.setString(1, trainno);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next() || rs.getInt("active") != 1) {
                    Utils.displayError("Selected train is inactive or does not exist. New arrivals are blocked.");
                    return false;
                }
            }
        }

        // check if both the platform and its station are active
        String platSql = "SELECT p.active AS plat_active, s.active AS stn_active " +
                         "FROM platform p " +
                         "JOIN station s ON p.stncode = s.stncode " +
                         "WHERE p.platno = ?;";
        try (PreparedStatement ps = c.prepareStatement(platSql)) {
            ps.setString(1, platno);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next() || rs.getInt("plat_active") != 1 || rs.getInt("stn_active") != 1) {
                    Utils.displayError("Selected platform or its station is inactive. New arrivals are blocked.");
                    return false;
                }
            }
        }

        return true;
    }

    private boolean hasScheduleConflict(Connection c, String excludeCallno, String trainno, String platno,
                                        Timestamp newArrat, Timestamp newDepat) throws SQLException {
        String sql = "SELECT callno, trainno, platno, arrat, depat, status " +
                     "FROM traincall " +
                     "WHERE trainno = ? OR platno = ?;";

        try (PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, trainno);
            ps.setString(2, platno);

            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    String existingCallno = rs.getString("callno");

                    // skip comparing the call against itself when editing or recording departure
                    if (excludeCallno != null && excludeCallno.equals(existingCallno)) {
                        continue;
                    }

                    String existingStatus = rs.getString("status");
                    Timestamp existingArrat = rs.getTimestamp("arrat");
                    Timestamp existingDepat = rs.getTimestamp("depat");

                    // cannot create a new unfinished Arrived call if one already exists
                    if (newDepat == null && "Arrived".equals(existingStatus)) {
                        Utils.displayError("Unresolved 'Arrived' call (" + existingCallno +
                                           ") already exists for this train or platform.");
                        return true;
                    }

                    // check if [newArrat, newDepat] overlaps with [existingArrat, existingDepat]
                    // two time ranges overlap if newArrat <= existingEnd AND newEnd >= existingArrat
                    Timestamp newEnd = (newDepat != null) ? newDepat : Timestamp.valueOf("9999-12-31 23:59:59");
                    Timestamp existingEnd = (existingDepat != null) ? existingDepat : Timestamp.valueOf("9999-12-31 23:59:59");

                    boolean startsBeforeOtherEnds = !newArrat.after(existingEnd);   // newArrat <= existingEnd
                    boolean endsAfterOtherStarts = !newEnd.before(existingArrat);   // newEnd >= existingArrat

                    if (startsBeforeOtherEnds && endsAfterOtherStarts) {
                        String depatText;
                        if (existingDepat == null) {
                            depatText = "Still Arrived";
                        } else {
                            depatText = existingDepat.toString();
                        }
                        
                        Utils.displayError("Schedule overlap with existing call " + existingCallno + " (" + existingArrat + " to " + depatText + ").");
                        return true;
                    }
                }
            }
        }
        return false;
    }

    private Map<String, Field> createCallFields() {
        Map<String, Field> fields = new LinkedHashMap<>();
        fields.put("Call Reference", new Field("callno", "Call Reference", "VARCHAR(16)"));
        fields.put("Train Reference", new Field("trainno", "Train Reference", "VARCHAR(12)"));
        fields.put("Platform Reference", new Field("platno", "Platform Reference", "VARCHAR(12)"));
        fields.put("Arrival Time", new Field("arrat", "Arrival Time", "DATETIME PAST", true));
        fields.put("Departure Time", new Field("depat", "Departure Time", "DATETIME PAST", true));
        fields.put("Status", new Field("status", "Status", "VARCHAR(15)"));
        fields.put("Remarks", new Field("remarks", "Remarks", "VARCHAR(255)", false));
        fields.put("Revision", new Field("revno", "Revision", "INT"));
        return fields;
    }

    private Timestamp toTimestamp(Object val) {
        if (val instanceof Timestamp ts) 
            return ts;
        if (val instanceof java.time.LocalDateTime ldt) 
            return Timestamp.valueOf(ldt);
        
        return null;
    }

    private void normalizeTimestamps(Map<String, Field> fields, Map<String, Object> origAttributes) {
        String[] timeKeys = {"Arrival Time", "Departure Time"};
        for (String key : timeKeys) {
            Field f = fields.get(key);
            if (f != null && f.getValue() != null) {
                Timestamp ts = toTimestamp(f.getValue());
                f.setValue(ts);
                if (origAttributes != null) {
                    origAttributes.put(key, ts);
                }
            }
        }
    }

    private boolean isValidTimeRange(Field arratField, Field depatField) {
        Timestamp arrat = toTimestamp(arratField.getValue());
        Timestamp depat = toTimestamp(depatField.getValue());
        if (arrat != null && depat != null && depat.before(arrat)) {
            Utils.displayError("Departure time cannot be earlier than arrival time (" + arrat + ").");
            return false;
        }
        return true;
    }
}