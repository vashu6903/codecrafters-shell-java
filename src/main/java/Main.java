import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Scanner;

public class Main {
    public static void main(String[] args) throws Exception {
        Scanner sc = new Scanner(System.in);

        while (true) {
            System.out.print("$ ");

            if (sc.hasNextLine()) {
                String input = sc.nextLine().trim();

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
                        String pathEnv = System.getenv("PATH");
                        boolean found = false;

                        if (pathEnv != null) {
                            String[] directories = pathEnv.split(File.pathSeparator);
                            for (String dir : directories) {
                                Path fullPath = Paths.get(dir, arg);
                                if (Files.exists(fullPath) && Files.isExecutable(fullPath)) {
                                    System.out.println(arg + " is " + fullPath.toString());
                                    found = true;
                                    break;
                                }
                            }
                        }

                        if (!found) {
                            System.out.println(arg + ": not found");
                        }
                    }
                    continue;
                }

                System.out.println(input + ": command not found");
            } else {
                break;
            }
        }

        sc.close();
    }
}