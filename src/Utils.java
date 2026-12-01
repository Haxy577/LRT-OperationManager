import java.math.BigDecimal;
import java.sql.*;
import java.sql.Date;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;

/**
 * A collection of static helper methods
 *
 * @author Richmond Salvador
 */
public class Utils {
    private static String URL = "jdbc:mysql://localhost:%s/G09_lrtops";
    private static String USER;
    private static String PASSWORD;
    private static int PORT;
    private static final int PADDING = 2;
    public static final Scanner SCANNER = new Scanner(System.in);
    public static final int MAX_WIDTH = 75;

    public static final String RESET = "\u001b[0m";
    public static final String BOLD = "\u001b[1m";
    public static final String RED = "\u001b[31m";
    public static final String GREEN = "\u001b[32m";


    public static void setDatabaseCredentials(String username, String password, int port) {
        USER = username;
        PASSWORD = password;
        PORT = port;
    }

    /**
     * Creates and returns a connection to the database.
     *
     * @return a connection object that is successfully connected to the database.
     *         It returns null if the connection failed.
     */
    public static Connection getSqlConnection() {
        try {
            Class.forName("com.mysql.cj.jdbc.Driver");
            return DriverManager.getConnection(String.format(URL, PORT), USER, PASSWORD);
        } catch (SQLException e) {
            String state = e.getSQLState();
            if (state.equals("28000")) Utils.displayError("Invalid username or password. Please try again.");
            else if (state.equals("08S01")) Utils.displayError("Database connection failed. Port number may be invalid.");
            else Utils.displayError("Database connection failed. Please try again.");
            return null;
        } catch (Exception e) {
            return null;
        }
    }

    public static void closeResources() {SCANNER.close();}

    /**
     * Gets an integer input of a user that is within the range of 1 to the specified max inclusive [1,max].
     *
     * @param max the maximum number the user can input, inclusive.
     * @return the valid integer input of the user that is within the specified range
     */
    public static int getIntInput(int max) {
        while (true) {
            System.out.print("Please enter your choice: ");
            String input = SCANNER.nextLine().trim();
            if (input.matches("^[0-9]{1,12}$")) {
                long choice = Long.parseLong(input);
                if (choice >= 1 && choice <= max) {
                    return (int) choice;
                }
            }
            // if input is invalid, then print error message
            System.out.println(RED + "Please enter an integer between 1 to " + max + "!" + RESET);
        }
    }

    /**
     * Displays a menu display with the prompt and the choices the user can pick.
     * Would also handle obtaining a valid input
     * from the user. It would return the corresponding index of the chosen option.
     *
     * @param prompt  a instruction telling the user what to do or what is the menu
     *                about
     * @param options an array of strings representing every choice the user can
     *                pick from
     * @return the corresponding index in the choices array representing the choice
     *         that the user made
     */
    public static int getIntChoice(String prompt, String[] options) {
        if (options == null || options.length < 1) {
            System.err.println("The provided options cannot be null nor empty");
            return -1;
        } System.out.println(prompt);
        int len = options.length;
        for (int i = 0; i < len; i++) System.out.printf("  [%d] %s\n", i + 1, options[i]);
        return getIntInput(len) - 1;
    }

    /**
     * Displays a menu display with the prompt and the choices the user can pick.
     * Would also handle obtaining a valid input
     * from the user. It would return the corresponding value of the chosen option.
     *
     * @param prompt  an instruction telling the user what to do or what the menu is
     *                about
     * @param options array of strings representing the choices to be displayed
     * @return the chosen option
     */
    public static String displayMenu(String prompt, String[] options) {
        if (options == null || options.length < 1) {
            System.err.println("The provided options cannot be null nor empty");
            return "";
        }
        System.out.println();
        return options[getIntChoice(prompt, options)];
    }

    /**
     * Returns the display size for each column in the specified result set metadata.
     *
     * @param data the result set metadata
     * @param padding an additional amount of space character to be appended to the final size
     * @return a linked hash map containing column names mapped to their calculated field sizes
     * @throws SQLException if an error occurs while reading metadata from the result set
     */
    public static LinkedHashMap<String, Integer> getFieldSizes(ResultSetMetaData data, int padding) throws SQLException {
        if (data == null) return new LinkedHashMap<>();
        int count = data.getColumnCount();
        LinkedHashMap<String, Integer> sizes = new LinkedHashMap<>(count);
        for (int i = 1; i <= count; i++) {
            String name = data.getColumnLabel(i);
            int size = Math.min(MAX_WIDTH, Math.max(data.getColumnDisplaySize(i), name.length()) + padding);
            sizes.put(name, size);
        } return sizes;
    }

    /**
     * Generates a divider based on the specified linked hash map
     *
     * @param fields a linked hash map containing column names mapped to their calculated size
     * @return a string that would be used to indicate the start/end of the table and to separate the labels from the results
     */
    public static String resultDivider(LinkedHashMap<String, Integer> fields) {
        if (fields == null) return "";
        StringBuilder divider = new StringBuilder("+");
        for (String f : fields.keySet()) divider.append("-".repeat(fields.get(f))).append("+");
        return divider.toString();
    }

    /**
     * Generates a string that would contain all the specified fields within the linked hash map and formatted to fit
     * the resulting table art
     *
     * @param fields a linked hash map containing column names mapped to their calculated size
     * @return a string that would contain the labels for each column
     */
    public static String resultLabels(LinkedHashMap<String, Integer> fields) {
        if (fields == null) return "";
        StringBuilder labels = new StringBuilder("|");
        for (String f : fields.keySet()) labels.append(BOLD + f + RESET).append(" ".repeat(fields.get(f) - f.length())).append("|");
        return labels.toString();
    }

    /**
     * Generates a string representing a single record within the specified result set. It would be formatted
     * according to the specified linked hashmap of fields
     *
     * @param res the result set of an SQL query
     * @param fields a linked hash map containing column names mapped to their calculated size
     * @throws SQLException if an error occurred with the specified result set
     */
    public static void displayRow(ResultSet res, LinkedHashMap<String, Integer> fields) throws SQLException {
        if (res == null) return;
        StringBuilder row = new StringBuilder("|");
        for (String f : fields.keySet()) {
            String val = res.getString(f);
            val = val == null ? "" : val;
            int width = fields.get(f);
            int len = val.length();
            if (len > width) val = val.substring(0, width - 3) + "..."; // truncate string if longer that reserved width
            row.append(val).append(" ".repeat(width - val.length())).append("|");
        } System.out.println(row);
    }

    /**
     * Displays the results of an SQL statement in the terminal in a formatted
     * manner.
     * It would first display the labels in the result, then every row in the
     * result.
     * It would print nothing if the specified result is null.
     *
     * @param result the result of the executed SQL statement
     */
    public static void displaySqlResult(ResultSet result) {
        if (result == null) return;
        try {
            ResultSetMetaData data = result.getMetaData();
            LinkedHashMap<String, Integer> fields = getFieldSizes(data, PADDING);
            String divider = resultDivider(fields);
            String labels = resultLabels(fields);

            // display result field labels
            System.out.println(divider + "\n" + labels + "\n" + divider);

            // display resulting rows
            int rows = 0;
            while (result.next()) {
                displayRow(result, fields);
                rows++;
            }
            System.out.println(divider);
            if (rows < 1) displayError("No results found.");
        } catch (Exception e) {displayDatabaseError(null, e);}
    }

    public static void displaySqlResult(String title, ResultSet result) {
        if (title == null || result == null) return;
        try {
            ResultSetMetaData data = result.getMetaData();
            LinkedHashMap<String, Integer> fields = getFieldSizes(data, PADDING);
            int len = 1;
            for (String s : fields.keySet()) len += fields.get(s) + 1;

            int inner = len - 2;
            System.out.println("+" + "-".repeat(inner) + "+");
            title = title.length() > inner ? title.substring(0, inner - 3) + "..." : title; // truncate
            int space = inner - title.length();
            int left = space / 2;
            int right = space - left;
            System.out.println("|" + " ".repeat(left) + BOLD + title + RESET + " ".repeat(right) + "|");
            displaySqlResult(result);
        } catch (Exception e) {displayDatabaseError(null, e);}
    }

    /**
     * Displays each record from the specified result set in a menu like format and prompts the user to select a specific
     * record according to its row_number value. It would then update the value of the specified identifier based on the chosen
     * record by the user. If the user were to leave the prompt blank, then it would just set its value to null.
     *
     * @param res the result set containing the records to display and select from
     * @param identifier the field whose value is used as the identifier for each selectable record
     */
    public static void retrieveRecordMenu(ResultSet res, Field identifier) {
        if (res == null) return;
        try {
            ResultSetMetaData data = res.getMetaData();
            LinkedHashMap<String, Integer> fields = getFieldSizes(data, PADDING);
            String divider = resultDivider(fields);
            String labels = resultLabels(fields);

            // display result field labels
            System.out.println("\n" + divider + "\n" + labels + "\n" + divider);

            // locate the identifier's column
            int idCol = findColumnIndex(data, identifier.getName());
            if (idCol == -1) {
                displayError("Identifier '" + identifier.getName() + "' not found in result.");
                identifier.setValue(null);
                return;
            }

            // store the identifier in a list
            List<Object> values = new ArrayList<>();

            // display and store the resulting rows
            while (res.next()) {
                values.add(res.getObject(idCol));
                displayRow(res, fields);
            } System.out.println(divider);

            // get the input of the user indicating which record they want to select
            String prompt = "Enter the corresponding row_num of the record you want to select (Leave blank to return): ";
            int len = values.size();

            // if no records were found, return
            if (len < 1) {
                displayError("No records found.");
                identifier.setValue(null);
                return;
            }

            while (true) {
                System.out.print(prompt);
                String input = SCANNER.nextLine().trim();
                if (input.isBlank()) {
                    identifier.setValue(null);
                    return;
                }
                if (input.matches("^[0-9]{1,12}$")) {
                    long choice = Long.parseLong(input);
                    if (choice >= 1 && choice <= len) {
                        identifier.setValue(values.get((int) choice - 1));
                        return;
                    }
                }
                // if input is invalid, then print error message
                System.out.println(RED + "Please enter an integer between 1 to " + len + "!" + RESET);
            }
        } catch (Exception e) {displayDatabaseError(null, e);}
    }

    /**
     * Finds the column index of the specified name in the result set metadata. It first matches against the
     * column labels (aliases), then falls back to the actual underlying column names. Any table alias prefix is ignored.
     *
     * @param data the metadata of the result set
     * @param name the column label or actual field name
     * @return the index of the specified column
     * @throws SQLException if the metadata cannot be read
     */
    private static int findColumnIndex(ResultSetMetaData data, String name) throws SQLException {
        String col = name.substring(name.lastIndexOf('.') + 1).replaceAll("[-_]", "");
        int count = data.getColumnCount();
        for (int i = 1; i <= count; i++) if (data.getColumnLabel(i).replaceAll("[-_]", "").equalsIgnoreCase(col)) return i;
        for (int i = 1; i <= count; i++) if (data.getColumnName(i).equalsIgnoreCase(col)) return i;
        return -1;
    }

    /**
     * Returns a list of options containing the labels and value of each field, a reset option,
     * a confirm option, and a return option
     *
     * @param fields the list of fields to be displayed
     * @return a list of options
     */
    public static List<String> createModifiableMenu(List<Field> fields) {
        if (fields == null) return new ArrayList<>();
        List<String> menu = new ArrayList<>();
        for (Field f : fields) {
            String label = f.getLabel();
            String paddedLabel;

            if (f.isRequired()) {
                paddedLabel = String.format("%-25s", label + " *");
                paddedLabel = paddedLabel.replace(" *", " " + RED + "*" + RESET);
            } else {
                paddedLabel = String.format("%-25s", label);
            }

            Object val = f.getValue();
            String displayValue;
            if (val == null) {
                displayValue = "None";
            } else {
                displayValue = val.toString();
            }

            menu.add(paddedLabel + " -> " + displayValue);
        }
        menu.add("Reset");
        menu.add("Confirm");
        menu.add("Return");
        return menu;
    }

    /**
     * Configures the values of the specified filters
     *
     * @param c connection to the database
     * @param mandatory filters that must be configured
     * @param optional filters that may be configured
     * @return configured filters
     */
    public static List<Filter> configureFilters(Connection c, List<Filter> mandatory, List<Filter> optional) {
        List<Filter> filters = new ArrayList<>();
        if (mandatory != null) filters.addAll(mandatory);
        if (optional != null) filters.addAll(optional);
        if (filters.isEmpty()) return null;

        while (true) {
            List<String> menu = createModifiableMenu(new ArrayList<>(filters));
            String prompt = "Modify all desired fields to search for, choose 'Confirm' after: ";
            String choice = displayMenu(prompt, menu.toArray(new String[0]));

            switch (choice) {
                case "Return" -> {return null;}
                case "Reset" -> {
                    if (mandatory != null) for (Filter f : mandatory) f.setValue(null);
                    if (optional != null) for (Filter f : optional) f.setValue(null);
                }
                case "Confirm" -> {
                    // make sure there are no null values in mandatory filters
                    if (mandatory != null && !checkAllFields(new ArrayList<>(mandatory))) continue;
                    if (!checkRanges(filters)) continue;

                    List<Filter> configured = new ArrayList<>();
                    // add filters before the having clause
                    for (Filter f : filters) if (f.getValue() != null && !f.isHaving()) configured.add(f);

                    // add filters on the having clause
                    for (Filter f : filters) if (f.getValue() != null && f.isHaving()) configured.add(f);
                    return configured;
                }
                default -> {
                    choice = choice.substring(0, choice.indexOf("->"))
                                   .replaceAll("\u001b\\[[;\\d]*m", "") // remove ANSI color codes
                                   .replace("*", "")                    // remove required asterisk
                                   .trim();
                    Filter filter = null;
                    for (Filter f : filters) if (f.getLabel().equalsIgnoreCase(choice)) filter = f;
                    if (filter == null) continue;

                    if (filter.getOptions() != null) {
                        List<String> options = new ArrayList<>(List.of(filter.getOptions()));
                        options.add("Reset");
                        prompt = "Enter " + filter.getLabel() + " filter value: ";
                        String sel = displayMenu(prompt, options.toArray(new String[0]));
                        if ("Reset".equalsIgnoreCase(sel)) filter.setValue(null);
                        else filter.setValue(sel);
                    } else if (filter.getReferenceSql() != null){
                        try (ResultSet res = c.prepareStatement(filter.getReferenceSql()).executeQuery()) {
                            String name = filter.getName();
                            name = name.substring(name.indexOf('.') == -1 ? 0 : name.indexOf('.') + 1); // remove the alias if there is
                            Field f = new Field(name, filter.getLabel(), filter.getType());
                            retrieveRecordMenu(res, f);
                            filter.setValue(f.getValue());
                        } catch (SQLException e) {Utils.displayDatabaseError(null, e);}
                    } else {
                        prompt = "Enter " + filter.getLabel() + " filter value (Leave blank to reset): ";
                        filter.setValue(getInput(prompt, filter.getType()));
                    }
                }
            }
        }
    }

    /**
     * Checks all filters with a pair of operator ranges (e.g., f1 = "<" f2 = ">"). It would check if the lower-bound
     * filter (i.e., has the operator containing ">") comes before the upper-bound filter (i.e., has the operator containing "<").
     *
     * @param filters the list of filters
     * @return true if all filters are valid, false otherwise
     */
    public static boolean checkRanges(List<Filter> filters) {
        for (Filter lo : filters) {
            if (lo.getValue() == null || !lo.getOperator().contains(">")) continue;
            for (Filter hi : filters) {
                if (hi == lo || hi.getValue() == null || !hi.getOperator().contains("<") || !lo.getName().equalsIgnoreCase(hi.getName())) continue;
                Object a = lo.getValue(), b = hi.getValue();
                if (a instanceof Comparable && a.getClass().equals(b.getClass())) {
                    if (((Comparable) a).compareTo(b) > 0) {
                        displayError(String.format("Invalid input: %s must come before %s", lo.getLabel(), hi.getLabel()));
                        return false;
                    }
                }
            }
        } return true;
    }

    /**
     * Configures the values of the specified filters and executes the SQL query based on the configured filters
     *
     * @param c connection to the database
     * @param headSql the SQL query consisting of the SELECT and FROM clauses
     * @param groupBy the SQL query consisting of the GROUP BY clause
     * @param tailSql the SQL query consisting of the ORDER BY and LIMIT clauses
     * @param mandatory filters that must be configured
     * @param optional filters that may be configured
     * @return the resulting ResultSet of the generated SQL query statement
     */
    public static ResultSet sqlSearch(Connection c, String headSql, String groupBy, String tailSql, List<Filter> mandatory, List<Filter> optional) {
        List<Filter> filters = configureFilters(c, mandatory, optional);
        if (filters == null) return null;
        StringBuilder query = new StringBuilder(headSql.trim());

        // add condition blocks for optional where clause filters
        if (optional != null) for (Filter f : optional) if (!f.isHaving()) appendClause(query, "WHERE", f);

        // append the groupBy clause if there is
        if (groupBy != null) {
            query.append(" ").append(groupBy.trim());
            // add condition blocks for optional having clause filters
            if (optional != null) for (Filter f : optional) if (f.isHaving()) appendClause(query, "HAVING", f);
        }

        // append the tailing sql statement if there is
        if (tailSql != null) query.append(" ").append(tailSql.trim());

        // execute the search
        try {
            PreparedStatement ps = prepareStatement(c, query.toString(), filters.toArray(new Field[0]));
            if (ps == null) return null;
            return ps.executeQuery();
        } catch (SQLException e) {
            displayDatabaseError(null, e);
            return null;
        }
    }

    /**
     * Appends the specified filter to the SQL query based on the specified keyword. Would update the filter's value
     * if its operator is LIKE to be in a formal of: '%value%'
     *
     * @param query the SQL query statement
     * @param keyword the keyword to append the filter to
     * @param filter the filter to append
     */
    public static void appendClause(StringBuilder query, String keyword, Filter filter) {
        if (filter == null || filter.getValue() == null) return;
        keyword = keyword.toUpperCase().trim();
        boolean hasKeyword = query.toString().contains(keyword);
        query.append(hasKeyword ? " AND " : String.format(" %s ", keyword));

        if ("LIKE".equalsIgnoreCase(filter.getOperator())) {
            query.append(String.format("%s LIKE ?", filter.getName()));
            String val = filter.getValue().toString();
            if (!val.startsWith("%") || !val.endsWith("%"))
                filter.setValue("%".concat(val).concat("%"));
        } else {
            query.append(String.format("%s %s ?", filter.getName(), filter.getOperator()));
        }
    }

    /**
     * Gets the string input of a user, validates the input, then return its
     * corresponding object value depending on the type.
     * If the input were to be blank, then it is assumed that the wanted input would
     * be null.
     *
     * @param prompt instruction to user
     * @param type   SQL type
     * @return the converted string input
     */
    public static Object getInput(String prompt, String type) {
        Object val = null;
        while (val == null) {
            System.out.print(prompt);
            String in = SCANNER.nextLine().trim();
            if (in.isEmpty())
                return null;
            val = parseInput(in, type);
        }
        return val;
    }

    /**
     * Gets the user input, validates it, then updates the value of the field based on the input of the user.
     * If the input is blank then it would set its value to null.
     *
     * @param field the field to be updated/modified
     */
    public static void updateValue(Field field) {
        String prompt = String.format("Enter %s (Leave blank to reset and return): ", field.getLabel());
        field.setValue(getInput(prompt, field.getType()));
    }

    /**
     * Validates the passed input and converts the input to its type if it were to be valid.
     * If the input is invalid then it would display an error message describing why its invalid.
     *
     * @param input the input of the user
     * @param type  SQL type
     * @return the converted string input
     */
    public static Object parseInput(String input, String type) {
        if (input == null || type == null)
            return null;
        type = type.trim().toUpperCase();
        boolean isUnsigned = type.contains("UNSIGNED");
        boolean isPositive = type.contains("POSITIVE");
        boolean noFuture = type.contains("PAST");
        String error = "";

        try {
            if (isUnsigned && input.contains("-")) { // Check if the number has to be unsigned
                displayInputError("SIGNED");
                return null;
            }
            if (type.contains("INT")) {
                error = "INT";
                long val = Long.parseLong(input);

                if (isPositive && val <= 0) {
                    displayInputError("POSITIVE");
                    return null;
                }

                if (type.contains("TINYINT")) {
                    if ((isUnsigned && val <= 255) || (!isUnsigned && val >= -128 && val <= 127)) return (int) val;
                }
                else if (type.contains("SMALLINT")) {
                    if ((isUnsigned && val <= 65535) || (!isUnsigned && val >= -32768 && val <= 32767)) return (int) val;
                }
                else if ((isUnsigned && val <= 4294967295L) || (!isUnsigned && val >= -2147483648 && val <= 2147483647)) return val;
                displayInputError("OVERFLOW");
                return null;
            }
            else if (type.contains("DATETIME")) {
                error = "DATETIME";
                Timestamp val = Timestamp.valueOf(input);
                if (noFuture && val.toLocalDateTime().isAfter(LocalDateTime.now())) {
                    displayInputError("FUTURE");
                    return null;
                } return val;
            } else if (type.contains("DATE")) {
                error = "DATE";
                Date val = Date.valueOf(input);
                if (noFuture && val.toLocalDate().isAfter(LocalDate.now())) {
                    displayInputError("FUTURE");
                    return null;
                } return val;
            } else if (type.contains("VARCHAR")) { // if its a varchar with a specified size
                error = "VARCHAR";
                if (type.indexOf('(') == -1) return input;
                int len = Integer.parseInt(type.substring(type.indexOf('(') + 1, type.indexOf(')')));
                if (input.length() > len) {
                    displayInputError("LENGTH");
                    return null;
                }
                return input;
            } else if (type.contains("DECIMAL")) {
                error = "DECIMAL";
                int deci = Integer.parseInt(type.substring(type.indexOf(',') + 1, type.indexOf(')')));
                int num = Integer.parseInt(type.substring(type.indexOf('(') + 1, type.indexOf(','))) - deci;
                String pattern = String.format("^-?(\\d{1,%d}(\\.\\d{1,%d})?|\\.\\d{1,%d})$", num, deci, deci);
                if (!input.matches(pattern)) {
                    displayInputError("PRECISION");
                    return null;
                }
                double val = Double.parseDouble(input);
                if (isPositive && val <= 0) {
                    displayInputError("POSITIVE");
                    return null;
                } return val;
            } else return null;
        } catch (Exception e) {
            displayInputError(error);
            return null;
        }
    }

    /**
     * Displays an input error message based on which type of input is expected.
     *
     * @param type SQL type
     */
    public static void displayInputError(String type) {
        String msg = switch (type) {
            case "INT", "INT UNSIGNED", "TINYINT", "SMALLINT", "INTEGER" -> "Please input an number/integer";
            case "DECIMAL" -> "Please input a decimal number";
            case "DATE" -> "Please input a date in this format (YYYY-MM-DD)";
            case "DATETIME" -> "Please input a date and time in this format (YYYY-MM-DD HH:MM:SS)";
            case "IDENTIFIER" -> "Please input a different value, this already exists in the database";
            case "SIGNED" -> "Please input a positive number";
            case "POSITIVE" -> "Please input a number greater than 0";
            case "NO_RECORD" -> "Please input an identifier for an existing record in the database";
            case "LENGTH" -> "Please input a shorter text";
            case "DELETE" -> "Cannot delete the record due to it being referenced in other table(s)";
            case "REFERENCE" -> "Cannot modify this field, this value is being referenced in other table(s)";
            case "PRECISION" -> "The decimal is to large/precise. Please enter a smaller/less precise number";
            case "OVERFLOW" -> "Please input a smaller number";
            case "FUTURE" -> "Date/time cannot be in the future";
            case "S/N_PLATFORM" -> "Southbound and Northbound Platforms must both exists";
            case "1_0_ONLY" -> "Input 1 or 0 only!";
            case "NULL" -> "Please input a value";
            default -> "Error";
        };
        displayError("Invalid input: " + msg);
    }

    /**
     * Display error messages regarding database errors.
     *
     * @param type type of error
     * @param e    the SQL exception
     */
    public static void displayDatabaseError(String type, Exception e) {
        if (e != null) {
            displayError("Database Error: " + e.toString());
            return;
        }
        String msg = switch (type) {
            case "REVISION" -> "Please try again, the record/table you are trying to update/delete is outdated";
            case "DELETE" -> "Please try again, the record you are trying to update/delete does not exist anymore";
            default -> "Error";
        };
        displayError("Database Error: " + msg);
    }

    /**
     * Prints the specified message to the console with its color being green
     *
     * @param msg the message to be displayed
     */
    public static void displaySuccess(String msg) {
        System.out.println(GREEN + msg + RESET);
    }

    /**
     * displays an error message
     *
     * @param msg the message to display
     */
    public static void displayError(String msg) {System.out.println(RED + msg + RESET);}

    /**
     * Checks if all specified fields have non-null values. Would output an error message per field that is null.
     *
     * @param fields the collection of fields to check
     * @return true if all fields have non-null values, false otherwise
     */
    public static boolean checkAllFields(List<Field> fields) {
        boolean confirm = true;
        for (Field f : fields) {
            if (f.getValue() == null) {
                Utils.displayError(String.format("Please input a value for %s", f.getLabel()));
                confirm = false;
            }
        }
        return confirm;
    }

    /**
     * Checks if the specified field and value combination exists within the
     * specified table. It strips any sql alias from the provided field name (e.g. t.trainno -> trainno)
     *
     * @param c connection to database
     * @param table the name of the table in the database
     * @param field the field in the database and the value to look for inside it
     * @return true if the record exists, false otherwise
     */
    public static boolean doesRecordExist(Connection c, String table, Field field) {
        if (c == null || table == null || field == null) return false;
        String col = field.getName();
        col = col.indexOf('.') == -1 ? col : col.substring(col.indexOf('.') + 1);
        String sql = String.format("SELECT 1 FROM %s WHERE %s = ?;", table, col);
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setObject(1, field.getValue(), field.getSqlType());
            return ps.executeQuery().next();
        } catch (SQLException e) {
            displayDatabaseError(null, e);
            return false;
        }
    }

    /**
     * Checks if north and south platform exist for a station
     *
     * @param c connection to database
     * @param field the reference to station
     * @return north == 1 && south == 1: 1| north == 0 && south == 1: 2| north == 1 && south == 0: 3| north == 0 && south == 0: -1
     */
    public static int doesSouthAndNorthExist(Connection c, Field field) {
        if (c == null || field == null) return -1;
        String sql = "SELECT " +
             "COUNT(CASE WHEN DIRECTN = 'Northbound' THEN 1 END) AS northbound, " +
             "COUNT(CASE WHEN DIRECTN = 'Southbound' THEN 1 END) AS southbound " +
             "FROM `platform` " +
             "WHERE stncode = ?";
        try (PreparedStatement ps = c.prepareStatement(sql)) {
                ps.setObject(1, field.getValue(), field.getSqlType());
                ResultSet rs = ps.executeQuery();
                if (rs.next()) {
                    int north = rs.getInt("northbound");
                    int south = rs.getInt("southbound");

                    if (north == 1 && south == 1) {
                        return 1;
                    } else if (north == 0 && south == 1) {
                        return 2;
                    } else if (north == 1 && south == 0) {
                        return 3;
                    } else if (north == 0 && south == 0) {
                        return -1;
                    }
                } 
            } catch (SQLException e) {
                displayDatabaseError(null, e);
                return -1;
        }
        return -1;
    }

    /**
     * Deletes a record in a table with the specified field and value combinations.
     * Could also check if other tables depend on this record,
     * if it does, then it does not delete the record.
     *
     * @param table the table of the record to be deleted
     * @param relatedTables checks these tables first if the value exists there. Can be null indicating to not check any tables
     * @param field the name, type, and value of the record to be deleted
     * @return true if the record was deleted, false otherwise
     */
    public static boolean safeDeleteRecord(Connection c, String table, String[] relatedTables, Field field) {
        if (c == null || table == null || field == null) return false;
        String sql = String.format("SELECT revno FROM %s WHERE %s = ?;", table, field.getName());

        try (PreparedStatement ps = prepareStatement(c, sql, new Field[]{field})) {
            // get revision number
            ResultSet res = ps.executeQuery();

            // if there was no match
            if (!res.next()) {
                displayInputError("NO_RECORD");
                return false;
            }
            int revno = res.getInt("revno");

            // check if value exists in other tables
            if (relatedTables != null) {
                for (String t : relatedTables) {
                    if (doesRecordExist(c, t, field)) {
                        displayInputError("DELETE");
                        return false;
                    }
                }
            }

            // delete the record
            sql = String.format("DELETE FROM %s WHERE %s = ? AND revno = ?;", table, field.getName());

            try (PreparedStatement del = c.prepareStatement(sql)) {
                del.setObject(1, field.getValue(), field.getSqlType());
                del.setInt(2, revno);
                return del.executeUpdate() != 0;
            } catch (SQLException e) {
                displayDatabaseError(null, e);
                return false;
            }
        } catch (SQLException e) {
            displayDatabaseError(null, e);
            return false;
        }
    }

    /**
     * Creates a prepared statement where it would automatically insert the
     * specified values to the provided sql statement.
     *
     * @param c connection to the database
     * @param sql the SQL statement with placeholders for every value
     * @param fields the fields to be inserted per placeholder
     * @return the prepared statement with a SQL statement ready to be run
     */
    public static PreparedStatement prepareStatement(Connection c, String sql, Field[] fields) {
        if (c == null || sql == null || fields == null) return null;
        try {
            PreparedStatement ps = c.prepareStatement(sql);
            for (int i = 1; i <= fields.length; i++) {
                Field f = fields[i - 1];
                Object val = f.getValue();
                SQLType typ = f.getSqlType();
                if (typ == null) ps.setObject(i, val);
                else ps.setObject(i, val, typ);
            }
            return ps;
        } catch (SQLException e) {displayDatabaseError(null, e);}
        return null;
    }

    /**
     * Useful to INSERT or UPDATE records.
     * Modifies the table stated on the SQL statement. The provided SQL statements must have the same amount of
     * placeholders as there are fields. The SQL statement should also be designed wherein it would follow the order
     * defined in the field list. If not then it could lead to unintended behavior.
     *
     * @param c connection to the database
     * @param sql the SQL statement with placeholders to run
     * @param fields the field values to be added per placeholder
     * @return true if the table was updated, false otherwise
     */
    public static boolean modifyTable(Connection c, String sql, List<Field> fields) {
        if (c == null || sql == null || fields == null) return false;
        try (PreparedStatement ps = prepareStatement(c, sql, fields.toArray(new Field[0]))) {
            if (ps == null) return false;
            if (ps.executeUpdate() == 0) {
                return false;
            }
            return true;
        } catch (Exception e) {
            displayDatabaseError(null, e);
            return false;
        }
    }

    /**
     * Queries the SQL and updates the specified fields stated in the SQL statement.
     *
     * @param c connection to the database
     * @param sql the SQL select query statement to obtain the values for each desired field
     * @param identifier the field to identify the record to be retrieved
     * @param fields the fields that would have their values updated based on the values of the current obtained record
     * @return a copy of the field values obtained, empty if the record does not exist
     */
    public static Map<String, Object> loadValues(Connection c, String sql, Field identifier, Map<String, Field> fields) {
        try (PreparedStatement ps = c.prepareStatement(sql)){
            ps.setObject(1, identifier.getValue(), identifier.getSqlType());
            Map<String, Object> values = new LinkedHashMap<>();

            try (ResultSet res = ps.executeQuery()) {
                if (!res.next()) {
                    return new LinkedHashMap<>();
                }
                for (String k : fields.keySet()) {
                    Field f = fields.get(k);
                    f.setValue(res.getObject(f.getName()));
                    values.put(k, f.getValue());
                }
            }
            return values;
        } catch (SQLException e) {
            Utils.displayDatabaseError(null, e);
            return new LinkedHashMap<>();
        }
    }

    /**
     * Obtains the next reference for the given identifier field similar to the autoincrement feature of SQL databases.
     *
     * @param table the table of the identifier field
     * @param identifier the identifier field to obtain the next reference for
     * @param prefix the expected prefix of the reference
     * @param defaultWidth the default width to use if the reference is not found (i.e. max space after prefix)
     */
    public static void getNextReference(String table, Field identifier, String prefix, long defaultWidth) {
        String col = identifier.getName();
        String sql = String.format("SELECT DISTINCT %1$s FROM %2$s WHERE %1$s LIKE ? ORDER BY LENGTH(%1$s) DESC, %1$s DESC LIMIT 1", col, table);

        try (Connection c = getSqlConnection()) {
            if (c == null) return;
            try (PreparedStatement ps = c.prepareStatement(sql)){
                ps.setString(1, prefix + "%");
                ResultSet rs = ps.executeQuery();
                long width = defaultWidth;
                long num = 0;

                if (rs.next()) {
                    // get the next number
                    String ref = rs.getString(1);
                    if (ref.matches(String.format("^(%s){1}[0-9]+", prefix))) { // check that it follows the format (i.e. prefix followed by digits)
                        num = Long.parseLong(ref.substring(prefix.length()));
                        width = ref.length() - prefix.length();
                    }
                }

                // autoincrement until the generated reference is unique
                do { identifier.setValue(String.format("%s%0" + width + "d", prefix, ++num));
                } while (doesRecordExist(c, table, identifier));
            }
        } catch (SQLException e) {Utils.displayDatabaseError(null, e);}
    }
}
