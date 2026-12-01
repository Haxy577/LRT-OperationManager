import java.sql.*;
import java.util.*;

/**
 * Member 2: Train management and supporting Service tasks
 * <p>
 * Member 2 owns train creation, search, retrieval, update, and controlled deletion. Compact
 * Service-task CRUD is integrated into the selected train workspace. Train creation requires its
 * operational reference, label, type, and all applicable specific attributes. Activation and revision
 * begin at 1; inapplicable attributes remain blank.
 * </p>
 * <p>
 * Search supports reference, label, type, activation, and principal Service duty, where applicable.
 * Selection loads saved values, visit references, and Service tasks if eligible. Ordinary edits protect
 * the reference. Current specification corrections must not imply that earlier visits carried a
 * calculated passenger load. Type changes are blocked once calls or tasks depend on the train.
 * Confirmed deletion requires no calls or tasks.
 * </p>
 * <p>
 * Task entry offers Service trains only, requires reference, actual date, category, positive duration,
 * and details, and rechecks eligibility on save. Search supports task reference, selected train, task
 * date, and category. Loading precedes correction; ordinary edits protect task identity and train
 * attribution. Confirmed deletion is limited to an erroneous task, not routine removal of completed
 * operational history. Member 2 does not create calls merely because a task was performed.
 * </p>
 *
 * @author Richmond Salvador
 */
public class Member2 implements Application {

    private Field selected = null;


    @Override
    public void menu() {
        while (true) {
            String[] options = {"Manage Trains", "Manage Support Tasks", "Generate Report", "Exit"};
            String prompt = "Choose which category you want to manage:";
            switch (Utils.displayMenu(prompt, options)) {
                case "Manage Trains" -> trainMenu();
                case "Manage Support Tasks" -> taskMenu();
                case "Generate Report" -> generateReport();
                default -> {return;}
            }
        }
    }

    private void trainMenu() {
        while (true) {
            String prompt = "Which operation do you wish to do:";
            List<String> menu = new ArrayList<>(List.of(
                    "Create Train", "Search Train",
                    String.format("Edit %s", selected != null ? selected.getValue() : "Train"),
                    String.format("Delete %s", selected != null ? selected.getValue() : "Train")
            ));
            if (selected != null) {
                menu.add(String.format("View %s Details", selected.getValue()));
                menu.add("Reset Selection");
            }
            menu.add("Return");
            String choice = Utils.displayMenu(prompt, menu.toArray(new String[0]));
            if (choice.contains("Create")) createTrain();
            else if (choice.contains("Search")) searchTrain();
            else if (choice.contains("Edit")) updateTrain();
            else if (choice.contains("Delete")) deleteTrain();
            else if (choice.contains("View")) displaySelected();
            else if (choice.contains("Reset Selection")) selected = null;
            else {
                selected = null;
                return;
            }
        }
    }

    private void taskMenu() {
        while (true) {
            String prompt = "Which operation do you wish to do:";
            List<String> menu = new ArrayList<>(List.of(
                    "Create Task", "Search Task",
                    String.format("Edit %s", selected != null ? selected.getValue() : "Task"),
                    String.format("Delete %s", selected != null ? selected.getValue() : "Task")
            ));
            if (selected != null) menu.add("Reset Selection");
            menu.add("Return");
            String choice = Utils.displayMenu(prompt, menu.toArray(new String[0]));
            if (choice.contains("Create")) createTask();
            else if (choice.contains("Search")) searchTask();
            else if (choice.contains("Edit")) updateTask();
            else if (choice.contains("Delete")) deleteTask();
            else if (choice.contains("Reset Selection")) selected = null;
            else {
                selected = null;
                return;
            }
        }
    }

    private void generateReport() {
        String sql = "SELECT t.trainno AS Train_Reference, t.label AS Label, t.traintyp AS Train_Type, " +
                "COUNT(c.callno) AS Call_Count, COUNT(DISTINCT p.stncode) AS Visited_Stations, MIN(c.arrat) AS Earliest, MAX(c.arrat) AS Latest " +
                "FROM train t LEFT JOIN traincall c ON t.trainno = c.trainno AND c.arrat >= ? AND c.arrat < DATE_ADD(?, INTERVAL 1 DAY) LEFT JOIN platform p ON c.platno = p.platno ";
        String groupBy = "GROUP BY t.trainno";
        String tail = "ORDER BY Call_Count DESC, t.trainno ASC;";
        String train = "SELECT ROW_NUMBER() OVER (ORDER BY t.traintyp ASC, t.trainno ASC) row_num, " +
                "t.trainno AS Train_Reference, t.label AS Label, t.traintyp AS Train_Type, " +
                "p.cars AS Car_Count, p.paxcap AS Passenger_Capacity, " +
                "s.dutytype AS Duty_Type, s.loadton AS Payload_Capacity, if(t.active = 1, 'Active', 'Inactive') AS Active " +
                "FROM train t LEFT JOIN passengertrain p ON t.trainno = p.trainno " +
                "LEFT JOIN servicetrain s ON t.trainno = s.trainno ORDER BY t.traintyp ASC, t.trainno ASC";
        List<Filter> mandatory = List.of(
                new Filter("c.arrat", "Start Date", "DATE", ">=", false, true),
                new Filter("c.arrat", "End Date", "DATE", "<", false, true)
        );
        List<Filter> optional = List.of(
                new Filter("t.trainno", "Train Reference", "VARCHAR(12)", train, "=", false),
                new Filter("t.traintyp", "Train Type", "VARCHAR(12)", "SELECT ROW_NUMBER() OVER (ORDER BY traintyp ASC) AS row_num, traintyp AS Train_Type, typedes AS Description FROM reftraintype", "=", false),
                new Filter("Call_Count", "Minimum Call Count", "INT UNSIGNED", ">=", true)
        );
        try (Connection c = Utils.getSqlConnection()){
            ResultSet res  = Utils.sqlSearch(c, sql, groupBy, tail, mandatory, optional);
            if (res != null) {
                System.out.println("\nReport 2: Train Visit Participation by Member 2 - Richmond Salvador");
                System.out.printf("Period: %s to %s (both dates are inclusive)\n", mandatory.get(0).getValue(), mandatory.get(1).getValue());
                System.out.println("Date basis: arrival time of each call");
                System.out.println("Filters:");
                for (Filter f : optional) if (f.getValue() != null) System.out.println(f);
                Utils.displaySqlResult("Train Visit Participation", res);
            }
        } catch (SQLException e) {Utils.displayDatabaseError(null, e);}
    }

    private void searchTrain() {
        String sql = "SELECT ROW_NUMBER() OVER (ORDER BY t.trainno ASC) row_num, " +
                "t.trainno AS Train_Reference, t.label AS Label, t.traintyp AS Train_Type, " +
                "p.cars AS Car_Count, p.paxcap AS Passenger_Capacity, " +
                "s.dutytype AS Duty_Type, s.loadton AS Payload_Capacity, if(t.active = 1, 'Active', 'Inactive') AS Active " +
                "FROM train t LEFT JOIN passengertrain p ON t.trainno = p.trainno " +
                "LEFT JOIN servicetrain s ON t.trainno = s.trainno ";
        String tail = "ORDER BY t.trainno ASC;";
        List<Filter> filters = List.of(
                new Filter("t.trainno", "Train Reference", "VARCHAR(12)", "=", false),
                new Filter("t.label", "Train Label", "VARCHAR(80)", "LIKE", false),
                new Filter("t.traintyp", "Train Type", "VARCHAR(12)", "SELECT ROW_NUMBER() OVER (ORDER BY traintyp ASC) AS row_num, traintyp AS Train_Type, typedes AS Description FROM reftraintype", "=", false),
                new Filter("t.active", "Train Activation Status", "TINYINT", new String[]{"1", "0"}, "=", false),
                new Filter("s.dutytype", "Train Duty Type", "VARCHAR(15)", "SELECT ROW_NUMBER() OVER (ORDER BY tasktype ASC) AS row_num, tasktype AS Duty_Type, taskdes AS Description FROM reftasktype", "=", false)
        );
        try (Connection c = Utils.getSqlConnection()){
            ResultSet res = Utils.sqlSearch(c, sql, null, tail, null, filters);
            Field identifier = new Field("t.trainno", "Train Reference", "VARCHAR(12)");
            Utils.retrieveRecordMenu(res, identifier);
            selected = identifier.getValue() == null ? null : identifier;
            if (selected != null) displaySelected();
        } catch (SQLException e) {Utils.displayDatabaseError(null, e);}
    }

    private void searchTask() {
        String sql = "SELECT ROW_NUMBER() OVER (ORDER BY s.taskdate DESC, s.taskno ASC) row_num, " +
                "s.taskno AS Task_Reference, s.taskdate AS Task_Date, s.tasktype AS Task_Type, s.hours AS Duration_In_Hours, " +
                "t.trainno AS Train_Reference, t.dutytype AS Duty_Type, t.loadton AS Payload_Capacity, s.details AS Details " +
                "FROM servicetask s JOIN servicetrain t ON s.trainno = t.trainno WHERE 1=1 ";
        String tail = "ORDER BY s.taskdate DESC, s.taskno ASC;";
        List<Filter> filters = List.of(
                new Filter("s.taskno", "Task Reference", "VARCHAR(16)", "=", false),
                new Filter("t.trainno", "Train Reference", "VARCHAR(12)", "=", false),
                new Filter("s.taskdate", "Task Date", "DATE PAST", "=", false),
                new Filter("s.tasktype", "Task Type", "VARCHAR(15)", "SELECT ROW_NUMBER() OVER (ORDER BY tasktype ASC) AS row_num, tasktype AS Task_Type, taskdes AS Description FROM reftasktype", "=", false)
        );
        try (Connection c = Utils.getSqlConnection()){
            ResultSet res = Utils.sqlSearch(c, sql, null, tail, null, filters);
            Field identifier = new Field("taskno", "Task Reference", "VARCHAR(16)");
            Utils.retrieveRecordMenu(res, identifier);
            selected = identifier.getValue() == null ? null : identifier;
        } catch (SQLException e) {Utils.displayDatabaseError(null, e);}
    }

    private void updateTrain() {
        Map<String, Field> fields = new LinkedHashMap<>();
        // Add modifiable fields
        fields.put("Train Label", new Field("label", "Train Label", "VARCHAR(80)"));
        fields.put("Train Type", new Field("traintyp", "Train Type", "VARCHAR(12)"));
        fields.put("Train Activation", new Field("active", "Train Activation", "TINYINT"));
        fields.put("Number of Cars", new Field("cars", "Number of Cars", "SMALLINT UNSIGNED POSITIVE"));
        fields.put("Passenger Capacity", new Field("paxcap", "Passenger Capacity", "INT UNSIGNED POSITIVE"));
        fields.put("Duty Type", new Field("dutytype", "Duty Type", "VARCHAR(15)"));
        fields.put("Load Capacity", new Field("loadton", "Load Capacity", "DECIMAL(8,2) UNSIGNED"));

        // add fields for search/conditions
        fields.put("Revision", new Field("revno", "Revision", "INT UNSIGNED"));
        fields.put("Train Reference", new Field("trainno", "Train Reference", "VARCHAR(12)"));

        try (Connection c = Utils.getSqlConnection()) {
            if (c == null) return;
            // get the record to be updated
            Field ref = fields.get("Train Reference");
            if (selected == null) {
                while (true) {
                    Utils.updateValue(ref);
                    if (ref.getValue() == null) return;
                    if (Utils.doesRecordExist(c, "train", ref)) break;
                    Utils.displayInputError("NO_RECORD");
                    selected = null;
                }
            } else ref.setValue(selected.getValue());

            // Retrieve and store the original values
            final String selectSql = "SELECT t.label, t.traintyp, p.cars, p.paxcap, s.dutytype, s.loadton, t.active, t.revno, t.trainno " +
                    "FROM train t LEFT JOIN passengertrain p ON t.trainno = p.trainno LEFT JOIN servicetrain s ON t.trainno = s.trainno " +
                    "WHERE t.trainno = ? ";
            Map<String, Object> originalValues = Utils.loadValues(c, selectSql, ref, fields);
            if (originalValues.isEmpty()) {
                Utils.displayDatabaseError("DELETE", null);
                selected = null;
                return;
            }

            while (true) {
                List<Field> active = new ArrayList<>();
                active.add(fields.get("Train Label"));
                active.add(fields.get("Train Type"));
                active.add(fields.get("Train Activation"));
                Field typ = fields.get("Train Type");
                String type = typ == null || typ.getValue() == null ? null : typ.getValue().toString();

                if ("Passenger".equalsIgnoreCase(type)) {
                    active.add(fields.get("Number of Cars"));
                    active.add(fields.get("Passenger Capacity"));
                    fields.get("Duty Type").setValue(null);
                    fields.get("Load Capacity").setValue(null);
                } else if ("Service".equalsIgnoreCase(type)) {
                    active.add(fields.get("Duty Type"));
                    active.add(fields.get("Load Capacity"));
                    fields.get("Number of Cars").setValue(null);
                    fields.get("Passenger Capacity").setValue(null);
                }

                List<String> menu = Utils.createModifiableMenu(active);
                String prompt = "Modify every field, then choose 'Confirm' afterwards:";
                String choice = Utils.displayMenu(prompt, menu.toArray(new String[0]));


                switch (choice) {
                    case "Return" -> {return;}
                    case "Reset" -> {for (String k : fields.keySet()) fields.get(k).setValue(originalValues.get(k));}
                    case "Confirm" -> {
                        if (!Utils.checkAllFields(active)) continue;
                        boolean hasTypeChange = !originalValues.get("Train Type").toString().equalsIgnoreCase(type);
                        if (saveTrainUpdate(c, fields, hasTypeChange)) {
                            selected = null;
                            return;
                        } else {
                            if (!Utils.doesRecordExist(c, "train", ref)) {
                                Utils.displayDatabaseError("DELETE", null);
                                selected = null;
                                return;
                            } else {
                                Utils.displayDatabaseError("REVISION", null);
                                originalValues = Utils.loadValues(c, selectSql, ref, fields);
                            }
                        }
                    }
                    default -> {
                        String key = choice.substring(0, choice.indexOf("->")).trim();
                        // can only change type if there is no record depending on train
                        if ("Train Type".equals(key)) {
                            if (Utils.doesRecordExist(c, "servicetask", ref) || Utils.doesRecordExist(c, "traincall", ref)) {
                                Utils.displayInputError("REFERENCE");
                                continue;
                            }
                        }
                        handleTrainInput(c, fields.get(key));
                    }
                }
            }
        } catch (SQLException e) {Utils.displayDatabaseError(null, e);}
    }

    private boolean saveTrainUpdate(Connection c, Map<String, Field> fields, boolean hasTypeChange) {
        String mainUpdate = "UPDATE train SET label = ?, traintyp = ?, active = ?, revno = revno + 1 WHERE revno = ? AND trainno = ?;";
        Field ref = fields.get("Train Reference");
        String type = fields.get("Train Type").getValue().toString();
        try {
            c.setAutoCommit(false);
            List<Field> mainValues = List.of(fields.get("Train Label"), fields.get("Train Type"), fields.get("Train Activation"), fields.get("Revision"), ref);
            boolean main = Utils.modifyTable(c, mainUpdate, mainValues);
            if (!main) {c.rollback(); return false;}
            boolean sub = false;

            if ("Passenger".equalsIgnoreCase(type)) {
                List<Field> subValues = List.of(fields.get("Number of Cars"), fields.get("Passenger Capacity"), fields.get("Revision"), ref);
                if (hasTypeChange) {
                    if (!Utils.safeDeleteRecord(c, "servicetrain", new String[]{"traincall", "servicetask"}, ref)) {
                        c.rollback();
                        return false;
                    }
                    String insert = "INSERT INTO passengertrain(cars, paxcap, revno, trainno) VALUES (?, ?, ? + 1, ?);";
                    sub = Utils.modifyTable(c, insert, subValues);
                } else {
                    String subUpdate = "UPDATE passengertrain SET cars = ?, paxcap = ?, revno = revno + 1 WHERE revno = ? AND trainno = ?;";
                    sub = Utils.modifyTable(c, subUpdate, subValues);
                }
            } else if ("Service".equalsIgnoreCase(type)) {
                List<Field> subValues = List.of(fields.get("Duty Type"), fields.get("Load Capacity"), fields.get("Revision"), ref);
                if (hasTypeChange) {
                    if (!Utils.safeDeleteRecord(c, "passengertrain", new String[]{"traincall", "servicetask"}, ref)) {
                        c.rollback();
                        return false;
                    }
                    String insert = "INSERT INTO servicetrain(dutytype, loadton, revno, trainno) VALUES (?, ?, ? + 1, ?);";
                    sub = Utils.modifyTable(c, insert, subValues);
                } else {
                    String subUpdate = "UPDATE servicetrain SET dutytype = ?, loadton = ?, revno = revno + 1 WHERE revno = ? AND trainno = ?;";
                    sub = Utils.modifyTable(c, subUpdate, subValues);
                }
            }

            if (sub) {
                c.commit();
                Utils.displaySuccess(String.format("%s has been successfully updated!", ref.getValue()));
                return true;
            } else c.rollback();
        } catch (SQLException e) {Utils.displayDatabaseError(null, e);}
        return false;
    }

    private void updateTask() {
        Map<String, Field> fields = new LinkedHashMap<>();
        // Add modifiable fields
        fields.put("Task Date", new Field("taskdate", "Task Date", "DATE PAST"));
        fields.put("Task Type", new Field("tasktype", "Task Type", "VARCHAR(15)"));
        fields.put("Duration in Hours", new Field("hours", "Duration in Hours", "DECIMAL(8,2) UNSIGNED POSITIVE"));
        fields.put("Details", new Field("details", "Details", "VARCHAR(255)"));

        int fieldNum = fields.size();

        // add fields for search/conditions
        fields.put("Revision", new Field("revno", "Revision", "INT UNSIGNED"));
        fields.put("Task Reference", new Field("taskno", "Task Reference", "VARCHAR(16)"));

        try (Connection c = Utils.getSqlConnection()) {
            // get the record to be updated
            Field ref = fields.get("Task Reference");
            if (selected == null) {
                while (true) {
                    Utils.updateValue(ref);
                    if (ref.getValue() == null) return;
                    if (Utils.doesRecordExist(c, "servicetask", ref)) break;
                    Utils.displayInputError("NO_RECORD");
                }
            } else ref.setValue(selected.getValue());

            // Retrieve and store the original values
            final String selectSql = "SELECT taskdate, tasktype, hours, details, revno, taskno FROM servicetask WHERE taskno = ?;";
            Map<String, Object> originalValues = Utils.loadValues(c, selectSql, ref, fields);
            if (originalValues.isEmpty()) {
                Utils.displayDatabaseError("DELETE", null);
                selected = null;
                return;
            }

            while (true) {
                List<String> menu = Utils.createModifiableMenu(new ArrayList<>(fields.values()).subList(0, fieldNum));
                String prompt = "Modify every fields, then choose 'Confirm' afterwards:";
                String choice = Utils.displayMenu(prompt, menu.toArray(new String[0]));

                switch (choice) {
                    case "Return" -> {return;}
                    case "Reset" -> {for (String k : fields.keySet()) fields.get(k).setValue(originalValues.get(k));}
                    case "Confirm" -> {
                        if (!Utils.checkAllFields(new ArrayList<>(fields.values()))) continue;
                        String update = "UPDATE servicetask SET taskdate = ?, tasktype = ?, hours = ?, details = ?, revno = revno + 1 WHERE revno = ? AND taskno = ?;";
                        try {
                            if (c == null) return;
                            c.setAutoCommit(false);

                            boolean res = Utils.modifyTable(c, update, new ArrayList<>(fields.values()));
                            if (!res) {
                                c.rollback();
                                // get the updated record
                                originalValues = Utils.loadValues(c, selectSql, ref, fields);
                                if (!originalValues.isEmpty()) Utils.displayDatabaseError("REVISION", null);
                                else {
                                    Utils.displayDatabaseError("DELETE", null);
                                    selected = null;
                                    return;
                                }
                            }
                            else {
                                c.commit();
                                Utils.displaySuccess(String.format("%s has been successfully updated!", fields.get("Task Reference").getValue()));
                                return;
                            }
                        } catch (SQLException e) {Utils.displayDatabaseError(null, e);}
                    }
                    default -> {
                        String key = choice.substring(0, choice.indexOf("->")).trim();
                        handleTaskInput(c, fields.get(key));
                    }
                }
            }
        } catch (SQLException e) {Utils.displayDatabaseError(null, e);}
    }

    private void deleteTrain() {
        String prompt = "Input the Train Reference of the record you wish to delete (blank to return): ";
        Field ref = new Field("trainno", "Train Reference", "VARCHAR(12)");

        try (Connection c = Utils.getSqlConnection()) {
            if (c == null) return;
            c.setAutoCommit(false);
            while (true) {
                if (selected == null) {
                    Object choice = Utils.getInput(prompt, ref.getType());
                    if (choice == null) return;
                    ref.setValue(choice);
                } else ref.setValue(selected.getValue());
                if (Utils.doesRecordExist(c, "train", ref)) break;
                Utils.displayInputError("NO_RECORD");
                selected = null;
            }
            while (true) {
                // show the record to be deleted
                String sql = "SELECT t.trainno AS Train_Reference, t.label AS Label, t.traintyp AS Train_Type, " +
                        "p.cars AS Car_Count, p.paxcap AS Passenger_Capacity, " +
                        "s.dutytype AS Duty_Type, s.loadton AS Payload_Capacity, if(t.active = 1, 'Active', 'Inactive') AS Active " +
                        "FROM train t LEFT JOIN passengertrain p ON t.trainno = p.trainno " +
                        "LEFT JOIN servicetrain s ON t.trainno = s.trainno " +
                        "WHERE t.trainno = ?;";

                try (PreparedStatement ps = Utils.prepareStatement(c, sql, new Field[]{ref})) {
                    Utils.displaySqlResult(ps.executeQuery());
                }

                // confirm if the user wants to delete the record
                String[] choices = {"Yes", "No"};
                String confirm = Utils.displayMenu("Are you sure you want to delete this record?", choices);
                if (confirm.equalsIgnoreCase("No")) return;

                boolean sub = false;

                // check dependencies
                if (Utils.doesRecordExist(c, "traincall", ref) || Utils.doesRecordExist(c, "servicetask", ref)) {
                    Utils.displayInputError("DELETE");
                    return;
                }

                if (Utils.doesRecordExist(c, "passengertrain", ref)) {
                    sub = Utils.safeDeleteRecord(c, "passengertrain", null, ref);
                } else if (Utils.doesRecordExist(c, "servicetrain", ref)) {
                    sub = Utils.safeDeleteRecord(c, "servicetrain", null, ref);
                } else sub = true;

                boolean main = false;
                if (sub) main = Utils.safeDeleteRecord(c, "train", null, ref); // only try to delete once child records are deleted

                if (main) {
                    c.commit();
                    selected = null;
                    Utils.displaySuccess(String.format("%s has been successfully deleted!", ref.getValue()));
                    return;
                } else {
                    c.rollback();
                    if (!Utils.doesRecordExist(c, "train", ref) && !Utils.doesRecordExist(c, "servicetrain", ref) && !Utils.doesRecordExist(c, "passengertrain", ref)) {
                        Utils.displayDatabaseError("DELETE", null);
                        selected = null;
                        return;
                    } else Utils.displayDatabaseError("REVISION", null);
                }
            }
        } catch (SQLException e) {Utils.displayDatabaseError(null, e);}
    }

    private void deleteTask() {
        String prompt = "Input the Task Reference of the record you wish to delete (blank to return): ";
        Field field = new Field("taskno", "Task Reference", "VARCHAR(16)");
        String sql = "SELECT s.taskno AS Task_Reference, s.taskdate AS Task_Date, s.tasktype AS Task_Type, s.hours AS Duration, " +
                "t.trainno AS Train_Reference, t.dutytype AS Duty_Type, t.loadton AS Payload_Capacity, s.details AS Details " +
                "FROM servicetask s JOIN servicetrain t ON s.trainno = t.trainno WHERE s.taskno = ?;";

        try (Connection c = Utils.getSqlConnection()) {
            if (c == null) return;
            c.setAutoCommit(false);
            while (true) {
                if (selected == null) {
                    Object choice = Utils.getInput(prompt, field.getType());
                    if (choice == null) return;
                    field.setValue(choice);
                } else field.setValue(selected.getValue());
                if (Utils.doesRecordExist(c, "servicetask", field)) break;
                Utils.displayInputError("NO_RECORD");
                selected = null;
            }
            while (true) {
                // show the task to be deleted
                try (PreparedStatement ps = Utils.prepareStatement(c, sql, new Field[]{field})) {
                    Utils.displaySqlResult(ps.executeQuery());
                }

                // confirm if the user wants to delete the record
                String[] choices = {"Yes", "No"};
                String confirm = Utils.displayMenu("Are you sure you want to delete this erroneous record?", choices);
                if (confirm.equalsIgnoreCase("No")) return;

                if (Utils.safeDeleteRecord(c, "servicetask", null, field)) {
                    c.commit();
                    selected = null;
                    Utils.displaySuccess(String.format("%s has been successfully deleted!", field.getValue()));
                    return;
                } else {
                    c.rollback();
                    if (!Utils.doesRecordExist(c, "servicetask", field)) {
                        Utils.displayDatabaseError("DELETE", null);
                        selected = null;
                        return;
                    } else Utils.displayDatabaseError("REVISION", null);
                }
            }
        } catch (SQLException e) {Utils.displayDatabaseError(null, e);}
    }

    private void createTrain() {
        Map<String, Field> fields = new LinkedHashMap<>();
        fields.put("Train Reference", new Field("trainno", "Train Reference", "VARCHAR(12)"));
        fields.put("Train Label", new Field("label", "Train Label", "VARCHAR(80)"));
        fields.put("Train Type", new Field("traintyp", "Train Type", "VARCHAR(12)"));
        fields.put("Number of Cars", new Field("cars", "Number of Cars", "SMALLINT UNSIGNED POSITIVE"));
        fields.put("Passenger Capacity", new Field("paxcap", "Passenger Capacity", "INT UNSIGNED POSITIVE"));
        fields.put("Duty Type", new Field("dutytype", "Duty Type", "VARCHAR(15)"));
        fields.put("Load Capacity", new Field("loadton", "Load Capacity", "DECIMAL(8,2) UNSIGNED"));

        try (Connection c = Utils.getSqlConnection()) {
            if (c == null) return;
            while (true) {
                List<Field> active = new ArrayList<>();
                active.add(fields.get("Train Label"));
                active.add(fields.get("Train Type"));

                Field typ = fields.get("Train Type");
                String type = typ == null || typ.getValue() == null ? null : typ.getValue().toString();

                if ("Passenger".equalsIgnoreCase(type)) {
                    active.add(fields.get("Number of Cars"));
                    active.add(fields.get("Passenger Capacity"));
                    fields.get("Duty Type").setValue(null);
                    fields.get("Load Capacity").setValue(null);
                } else if ("Service".equalsIgnoreCase(type)) {
                    active.add(fields.get("Duty Type"));
                    active.add(fields.get("Load Capacity"));
                    fields.get("Number of Cars").setValue(null);
                    fields.get("Passenger Capacity").setValue(null);
                }

                List<String> menu = Utils.createModifiableMenu(active);
                String prompt = "Modify every field, then choose 'Confirm' afterwards:";
                String choice = Utils.displayMenu(prompt, menu.toArray(new String[0]));

                switch (choice) {
                    case "Return" -> {return;}
                    case "Reset" -> {for (Field f : fields.values()) f.setValue(null);}
                    case "Confirm" -> {
                        if (!Utils.checkAllFields(active)) continue;
                        if (saveTrainRecord(c, new ArrayList<>(fields.values()))) return;
                    }
                    default -> {
                        String key = choice.substring(0, choice.indexOf("->")).trim();
                        handleTrainInput(c, fields.get(key));
                    }
                }
            }
        } catch (SQLException e) {Utils.displayDatabaseError(null, e);}
    }

    private void handleTrainInput(Connection c, Field field) {
        switch (field.getName()) {
            case "trainno" -> {
                while (true) {
                    Utils.updateValue(field);
                    if (field.getValue() == null) return;
                    if (!Utils.doesRecordExist(c, "train", field)) break;
                    Utils.displayInputError("IDENTIFIER");
                }
            }
            case "traintyp" -> {
                String sql = "SELECT ROW_NUMBER() OVER (ORDER BY traintyp ASC) AS row_num, traintyp AS Train_Type, typedes AS Description FROM reftraintype";
                try (ResultSet res = c.prepareStatement(sql).executeQuery()) {
                    Utils.retrieveRecordMenu(res, field);
                } catch (Exception e) {Utils.displayDatabaseError(null, e);}
            }
            case "dutytype" -> {
                String sql = "SELECT ROW_NUMBER() OVER (ORDER BY tasktype ASC) AS row_num, tasktype AS Duty_Type, taskdes AS Description FROM reftasktype";
                try (ResultSet res = c.prepareStatement(sql).executeQuery()) {
                    Utils.retrieveRecordMenu(res, field);
                } catch (Exception e) {Utils.displayDatabaseError(null, e);}
            }
            case "active" -> {
                String[] status = {"Active", "Inactive", "Reset"};
                String sel = Utils.displayMenu("Choose the activation status of this train: ", status);
                if (sel == null || "Reset".equalsIgnoreCase(sel)) field.setValue(null);
                else {
                    String val = "Active".equals(sel) ? "1" : "0";
                    field.setValue(Utils.parseInput(val, field.getType()));
                }
            }
            case "label", "cars", "paxcap", "loadton" -> Utils.updateValue(field);
        }
    }

    private boolean saveTrainRecord (Connection c, List<Field> fields) {
        final String sqlTrain = "INSERT INTO train (trainno, label, traintyp, active, revno) VALUES (?, ?, ?, 1, 1);";
        final String sqlPassenger = "INSERT INTO passengertrain (trainno, cars, paxcap, revno) VALUES (?, ?, ?, 1);";
        final String sqlService = "INSERT INTO servicetrain (trainno, dutytype, loadton, revno) VALUES (?, ?, ?, 1);";

        try {
            c.setAutoCommit(false);
            String typ = Field.searchByName("traintyp", fields) == null ? null : Field.searchByName("traintyp", fields).getValue().toString();

            // generate reference based on type
            Field ref = Field.searchByName("trainno", fields);
            Utils.getNextReference("train", ref, "Passenger".equalsIgnoreCase(typ) ? "TR" : "SV", 5);

            List<Field> inserts = List.of(
                    ref,
                    Field.searchByName("label", fields),
                    Field.searchByName("traintyp", fields)
            );

            boolean main = Utils.modifyTable(c, sqlTrain, inserts);
            if (!main) {
                c.rollback();
                return false;
            }

            boolean sub = false;

            if ("Passenger".equalsIgnoreCase(typ)) {
                inserts = List.of(
                        Field.searchByName("trainno", fields),
                        Field.searchByName("cars", fields),
                        Field.searchByName("paxcap", fields)
                );
                sub = Utils.modifyTable(c, sqlPassenger, inserts);
            } else if ("Service".equalsIgnoreCase(typ)) {
                inserts = List.of(
                        Field.searchByName("trainno", fields),
                        Field.searchByName("dutytype", fields),
                        Field.searchByName("loadton", fields)
                );
                sub = Utils.modifyTable(c, sqlService, inserts);
            }

            if (sub) {
                c.commit();
                Utils.displaySuccess(String.format("%s has been successfully created!", Field.searchByName("trainno", fields).getValue()));
                return true;
            }
            else {
                c.rollback();
                return false;
            }
        } catch (SQLException e) {Utils.displayDatabaseError(null, e);}
        return false;
    }

    private void createTask() {
        final String sql = "INSERT INTO servicetask (taskno, trainno, taskdate, tasktype, hours, details, revno) VALUES (?, ?, ?, ?, ?, ?, 1);";
        Map<String, Field> fields = new LinkedHashMap<>();
        fields.put("Task Reference", new Field("taskno", "Task Reference", "VARCHAR(16)"));
        fields.put("Train Reference", new Field("trainno", "Train Reference", "VARCHAR(12)"));
        fields.put("Task Date", new Field("taskdate", "Task Date", "DATE PAST"));
        fields.put("Task Type", new Field("tasktype", "Task Type", "VARCHAR(15)"));
        fields.put("Duration in Hours", new Field("hours", "Duration in Hours", "DECIMAL(8,2) UNSIGNED POSITIVE"));
        fields.put("Details", new Field("details", "Details", "VARCHAR(255)"));

        List<Field> active = new ArrayList<>(fields.values());
        active.remove(fields.get("Task Reference"));

        while (true) {
            List<String> menu = Utils.createModifiableMenu(active);
            String prompt = "Modify every field, then choose 'Confirm' afterwards:";
            String choice = Utils.displayMenu(prompt, menu.toArray(new String[0]));

            try (Connection c = Utils.getSqlConnection()) {
                if (c == null) return;
                switch (choice) {
                    case "Return" -> {return;}
                    case "Reset" -> {for (Field f : fields.values()) f.setValue(null);}
                    case "Confirm" -> {
                        if (!Utils.checkAllFields(active)) continue;
                        c.setAutoCommit(false);

                        // check if train is still eligible
                        String train = "SELECT t.active FROM train t JOIN servicetrain s ON t.trainno = s.trainno WHERE t.trainno = ?";
                        Field trainNo = fields.get("Train Reference");
                        try (PreparedStatement ps = c.prepareStatement(train)) {
                            ps.setObject(1, trainNo.getValue(), trainNo.getSqlType());
                            ResultSet rs = ps.executeQuery();
                            if (!rs.next()) {
                                Utils.displayError("Please try again, the train inputted does not exists anymore");
                                fields.get("Train Reference").setValue(null);
                                continue;
                            }
                            else if (!rs.getBoolean(1)) {
                                Utils.displayError("Please try again, the train is no longer active");
                                fields.get("Train Reference").setValue(null);
                                continue;
                            }
                        }

                        // generate reference
                        Utils.getNextReference("servicetask", fields.get("Task Reference"), "TK", 7);

                        boolean res = Utils.modifyTable(c, sql, new ArrayList<>(fields.values()));
                        if (res) {
                            c.commit();
                            Utils.displaySuccess(String.format("%s has been successfully created!", fields.get("Task Reference").getValue()));
                            return;
                        } else c.rollback();
                    }
                    default -> {
                        String key = choice.substring(0, choice.indexOf("->")).trim();
                        handleTaskInput(c, fields.get(key));
                    }
                }
            } catch (SQLException e) {Utils.displayDatabaseError(null, e);}
        }
    }

    private void handleTaskInput(Connection c, Field field) {
        switch (field.getName()) {
            case "taskno" -> {
                while (true) {
                    Utils.updateValue(field);
                    if (field.getValue() == null) return;
                    if (!Utils.doesRecordExist(c, "servicetask", field)) break;
                    Utils.displayInputError("IDENTIFIER");
                }
            }
            case "trainno" -> {
                String sql = "SELECT ROW_NUMBER() OVER (ORDER BY s.trainno ASC) AS row_num, s.trainno AS Train_Reference, s.dutytype AS Duty_Type, s.loadton AS Payload_Capacity FROM servicetrain s JOIN train t ON s.trainno = t.trainno WHERE t.active = 1;";
                try (ResultSet res = c.prepareStatement(sql).executeQuery()) {
                    Utils.retrieveRecordMenu(res, field);
                } catch (Exception e) {Utils.displayDatabaseError(null, e);}
            }
            case "tasktype" -> {
                String sql = "SELECT ROW_NUMBER() OVER (ORDER BY tasktype ASC) AS row_num, tasktype AS Task_Type, taskdes AS Description FROM reftasktype";
                try (ResultSet res = c.prepareStatement(sql).executeQuery()) {
                    Utils.retrieveRecordMenu(res, field);
                } catch (Exception e) {Utils.displayDatabaseError(null, e);}
            }
            case "taskdate", "hours", "details" -> Utils.updateValue(field);
        }
    }

    private void displaySelected() {
        if (selected == null) return;
        String train = "SELECT t.trainno AS Train_Reference, t.label AS Label, t.traintyp AS Train_Type, " +
                "p.cars AS Car_Count, p.paxcap AS Passenger_Capacity, " +
                "s.dutytype AS Duty_Type, s.loadton AS Payload_Capacity, if(t.active = 1, 'Active', 'Inactive') AS Active " +
                "FROM train t LEFT JOIN passengertrain p ON t.trainno = p.trainno " +
                "LEFT JOIN servicetrain s ON t.trainno = s.trainno WHERE t.trainno = ?;";
        String calls = "SELECT callno AS Call_Reference, trainno AS Train_Reference, platno AS Platform_Number, " +
                "arrat AS Arrival_Time, depat AS Departure_Time, status AS Status, remarks AS Remarks " +
                "FROM traincall WHERE trainno = ? ORDER BY arrat DESC, callno ASC;";
        String tasks = "SELECT taskno AS Task_Reference, trainno AS Train_Reference, taskdate AS Task_Date, " +
                "tasktype AS Task_Type, hours AS Duration_In_Hours, details AS Details " +
                "FROM servicetask WHERE trainno = ? ORDER BY taskdate DESC, taskno ASC;";

        try (Connection c = Utils.getSqlConnection()) {
            if (c == null) return;

            // make sure that the record still exists
            if (!Utils.doesRecordExist(c, "train", selected)) {
                Utils.displayDatabaseError("DELETE", null);
                selected = null;
                return;
            }

            // show the train details
            System.out.println();
            try (PreparedStatement ps = Utils.prepareStatement(c, train, new Field[]{selected})) {
                Utils.displaySqlResult(String.format("%s Details", selected.getValue()), ps.executeQuery());
            }

            // show traincalls of the selected train
            System.out.println();
            try (PreparedStatement ps = Utils.prepareStatement(c, calls, new Field[]{selected})) {
                Utils.displaySqlResult(String.format("Train Call Records of %s", selected.getValue()), ps.executeQuery());
            } System.out.println("Note: no records only means that there are no calls recorded, not that no movement occurred");

            // show servicetasks assigned to train only if its a service train
            System.out.println();
            if (Utils.doesRecordExist(c, "servicetrain", selected)) {
                try (PreparedStatement ps = Utils.prepareStatement(c, tasks, new Field[]{selected})) {
                    Utils.displaySqlResult(String.format("Service Tasks Assigned To %s", selected.getValue()), ps.executeQuery());
                } System.out.println("Note: no records does not mean no task was performed outside stations");
            } else System.out.println("Service Tasks: Not applicable since this is a passenger train");
        } catch (SQLException e) {Utils.displayDatabaseError(null, e);}
    }
}