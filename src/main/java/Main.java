import java.util.Scanner;

public class Main {
    public static void main(String[] args) throws Exception {
        Scanner scanner = new Scanner(System.in);

        while (true) {
            System.out.print("$ ");

            if (scanner.hasNextLine()) {
                String input = scanner.nextLine().trim();

                if (input.isEmpty()) {
                    continue;
                }

                if (input.equals("exit 0") || input.equals("exit")) {
                    break;
                }

                if (input.startsWith("echo ")) {
                    String message = input.substring(5);
                    System.out.println(message);
                    continue;
                }

                if (input.startsWith("type ")) {
                    String arg = input.substring(5).trim();
                    if (arg.equals("echo") || arg.equals("exit") || arg.equals("type")) {
                        System.out.println(arg + " is a shell builtin");
                    } else {
                        System.out.println(arg + ": not found");
                    }
                    continue;
                }

                System.out.println(input + ": command not found");
            } else {
                break;
            }
        }

        scanner.close();
    }
}