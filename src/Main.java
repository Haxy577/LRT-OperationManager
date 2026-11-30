/*
    Note: Stay in LRT-OperationManager folder and run the commands in cmd

    Steps to run the program:
    1. Compile: javac -cp "lib\mysql-connector-j-26.10.0.jar" -d out src\*.java     (Windows)
                javac -cp "lib/mysql-connector-j-26.10.0.jar" -d out src/*.java     (Mac)
    2. Run: java -cp "out;lib\mysql-connector-j-26.10.0.jar" Main   (Windows)
            java -cp "out:lib/mysql-connector-j-26.10.0.jar" Main   (Mac) 
*/

import java.sql.Connection;
import java.sql.SQLException;

public class Main {
    public static void main(String[] args) {
        // Database login
        while (true) {
            System.out.println("--- Database Login ---");

            Object username = Utils.getInput("Enter database username (Blank to exit): ", "VARCHAR");
            if (username == null) {
                System.out.println("Exiting application...");
                Utils.closeResources();
                return;
            }
            Object password = Utils.getInput("Enter database password (Blank to exit): ", "VARCHAR");
            if (password == null) {
                System.out.println("Exiting application...");
                Utils.closeResources();
                return;
            }
            Object port = Utils.getInput("Enter port number (Blank to exit): ", "UNSIGNED INT");
            if (port == null) {
                System.out.println("Exiting application...");
                Utils.closeResources();
                return;
            }

            Utils.setDatabaseCredentials(username.toString(), password.toString(), Integer.parseInt(port.toString()));

            try (Connection connection = Utils.getSqlConnection()) {
                if (connection != null) {
                    System.out.println(Utils.GREEN + "Database connection successful!" + Utils.RESET);
                    break;
                }
            } catch (SQLException e) {
                Utils.displayError("Database connection failed. Please try again.");
            }
        }

        String[] options = {
            "Member 1: Station Management",
            "Member 2: Train Management",
            "Member 3: Train Call Management",
            "Member 4: Passenger Flow Management",
            "Exit"
        };
        while (true) {
            String choice = Utils.displayMenu("--- LRT Database Application ---", options);
            switch (choice) {
                case "Member 1: Station Management" -> new Member1().menu();
                case "Member 2: Train Management" -> new Member2().menu();
                case "Member 3: Train Call Management" -> new Member3().menu();
                case "Member 4: Passenger Flow Management" -> new Member4().menu();
                case "Exit" -> {
                    System.out.println("Exiting application...");
                    Utils.closeResources();
                    return;
                }
            }
        }
    }
}
