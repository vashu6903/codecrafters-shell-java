import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.Scanner;

public class Main {
    public static void main(String[] args) throws Exception {
        Scanner sc = new Scanner(System.in);
        File currentDirFile = new File(System.getProperty("user.dir"));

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
                    
                    if (arg.equals("echo") || arg.equals("exit") || arg.equals("type") || arg.equals("pwd") || arg.equals("cd")) {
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

                if (input.equals("pwd")) {
                    System.out.println(currentDirFile.getAbsolutePath());
                    continue;
                }

                if (input.startsWith("cd ")) {
                    String targetPath = input.substring(3).trim();
                    File targetDir;

                    if (targetPath.equals("~")) {
                        String homeEnv = System.getenv("HOME");
                        if (homeEnv != null) {
                            targetDir = new File(homeEnv);
                        } else {
                            targetDir = currentDirFile;
                        }
                    } else if (Paths.get(targetPath).isAbsolute()) {
                        targetDir = new File(targetPath);
                    } else {
                        targetDir = new File(currentDirFile, targetPath);
                    }

                    if (targetDir.exists() && targetDir.isDirectory()) {
                        currentDirFile = targetDir.getCanonicalFile();
                    } else {
                        System.out.println("cd: " + targetPath + ": No such file or directory");
                    }
                    continue;
                }

                String[] commands = input.split("\\s+");
                String command = commands[0];

                String pathEnv = System.getenv("PATH");
                boolean foundExecutable = false;

                if (pathEnv != null) {
                    String[] directories = pathEnv.split(File.pathSeparator);
                    for (String dir : directories) {
                        Path fullPath = Paths.get(dir, command);
                        if (Files.exists(fullPath) && Files.isExecutable(fullPath)) {
                            foundExecutable = true;
                            break;
                        }
                    }
                }

                if (foundExecutable) {
                    List<String> commandList = new ArrayList<>();
                    commandList.add(command);
                    for (int i = 1; i < commands.length; i++) {
                        commandList.add(commands[i]);
                    }

                    ProcessBuilder pb = new ProcessBuilder(commandList);
                    pb.directory(currentDirFile);
                    pb.inheritIO();
                    Process process = pb.start();
                    process.waitFor();
                } else {
                    System.out.println(input + ": command not found");
                }
            } else {
                break;
            }
        }

        sc.close();
    }
}