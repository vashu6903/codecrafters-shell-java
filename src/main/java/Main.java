import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.PipedInputStream;
import java.io.PipedOutputStream;
import java.io.PrintStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.Scanner;

public class Main {
    static class BackgroundJob {
        int id;
        Process process;
        String commandStr;

        BackgroundJob(int id, Process process, String commandStr) {
            this.id = id;
            this.process = process;
            this.commandStr = commandStr;
        }
    }

    private static List<BackgroundJob> activeJobs = new ArrayList<>();

    public static void main(String[] args) throws Exception {
        Scanner sc = new Scanner(System.in);
        File currentDirFile = new File(System.getProperty("user.dir"));

        while (true) {
            reapCompletedJobs(true);
            
            System.out.print("$ ");

            if (sc.hasNextLine()) {
                String input = sc.nextLine().trim();

                if (input.isEmpty()) {
                    continue;
                }

                if (input.equals("exit 0") || input.equals("exit")) {
                    break;
                }

                List<String> argsList = parseArguments(input);
                if (argsList.isEmpty()) {
                    continue;
                }

                boolean runInBackground = false;
                if (argsList.get(argsList.size() - 1).equals("&")) {
                    runInBackground = true;
                    argsList.remove(argsList.size() - 1);
                }

                if (argsList.isEmpty()) {
                    continue;
                }

                if (argsList.contains("|")) {
                    List<List<String>> pipelineStages = new ArrayList<>();
                    List<String> currentStage = new ArrayList<>();
                    
                    for (String arg : argsList) {
                        if (arg.equals("|")) {
                            if (!currentStage.isEmpty()) {
                                pipelineStages.add(currentStage);
                                currentStage = new ArrayList<>();
                            }
                        } else {
                            currentStage.add(arg);
                        }
                    }
                    if (!currentStage.isEmpty()) {
                        pipelineStages.add(currentStage);
                    }

                    if (pipelineStages.size() >= 2) {
                        executeMultiStagePipeline(pipelineStages, currentDirFile);
                    }
                    continue;
                }

                String redirectOutFile = null;
                String redirectErrFile = null;
                boolean appendOut = false;
                boolean appendErr = false;
                int redirectIndex = -1;

                for (int i = 0; i < argsList.size(); i++) {
                    String arg = argsList.get(i);
                    if (arg.equals(">") || arg.equals("1>")) {
                        if (i + 1 < argsList.size()) {
                            redirectOutFile = argsList.get(i + 1);
                            appendOut = false;
                            redirectIndex = i;
                            break;
                        }
                    } else if (arg.equals(">>") || arg.equals("1>>")) {
                        if (i + 1 < argsList.size()) {
                            redirectOutFile = argsList.get(i + 1);
                            appendOut = true;
                            redirectIndex = i;
                            break;
                        }
                    } else if (arg.equals("2>")) {
                        if (i + 1 < argsList.size()) {
                            redirectErrFile = argsList.get(i + 1);
                            appendErr = false;
                            redirectIndex = i;
                            break;
                        }
                    } else if (arg.equals("2>>")) {
                        if (i + 1 < argsList.size()) {
                            redirectErrFile = argsList.get(i + 1);
                            appendErr = true;
                            redirectIndex = i;
                            break;
                        }
                    }
                }

                if (redirectIndex != -1) {
                    argsList.remove(redirectIndex + 1);
                    argsList.remove(redirectIndex);
                }

                PrintStream originalOut = System.out;
                PrintStream originalErr = System.err;
                PrintStream fileOut = null;
                PrintStream fileErr = null;

                if (redirectOutFile != null) {
                    File file = new File(redirectOutFile);
                    if (!file.isAbsolute()) {
                        file = new File(currentDirFile, redirectOutFile);
                    }
                    if (file.getParentFile() != null && !file.getParentFile().exists()) {
                        file.getParentFile().mkdirs();
                    }
                    fileOut = new PrintStream(new FileOutputStream(file, appendOut));
                    System.setOut(fileOut);
                }

                if (redirectErrFile != null) {
                    File file = new File(redirectErrFile);
                    if (!file.isAbsolute()) {
                        file = new File(currentDirFile, redirectErrFile);
                    }
                    if (file.getParentFile() != null && !file.getParentFile().exists()) {
                        file.getParentFile().mkdirs();
                    }
                    fileErr = new PrintStream(new FileOutputStream(file, appendErr));
                    System.setErr(fileErr);
                }

                String command = argsList.get(0);

                if (command.equals("echo")) {
                    executeEcho(argsList);
                    resetStreams(originalOut, originalErr, fileOut, fileErr);
                    continue;
                }

                if (command.equals("type")) {
                    executeType(argsList);
                    resetStreams(originalOut, originalErr, fileOut, fileErr);
                    continue;
                }

                if (command.equals("pwd")) {
                    System.out.println(currentDirFile.getAbsolutePath());
                    resetStreams(originalOut, originalErr, fileOut, fileErr);
                    continue;
                }

                if (command.equals("cd")) {
                    currentDirFile = executeCd(argsList, currentDirFile);
                    resetStreams(originalOut, originalErr, fileOut, fileErr);
                    continue;
                }

                if (command.equals("jobs")) {
                    int total = activeJobs.size();
                    for (int i = 0; i < total; i++) {
                        BackgroundJob job = activeJobs.get(i);
                        String marker = " ";
                        if (i == total - 1) {
                            marker = "+";
                        } else if (i == total - 2) {
                            marker = "-";
                        }

                        if (job.process.isAlive()) {
                            System.out.println("[" + job.id + "]" + marker + "  Running                 " + job.commandStr + " &");
                        } else {
                            System.out.println("[" + job.id + "]" + marker + "  Done                    " + job.commandStr);
                        }
                    }
                    
                    List<BackgroundJob> toRemove = new ArrayList<>();
                    for (BackgroundJob job : activeJobs) {
                        if (!job.process.isAlive()) {
                            toRemove.add(job);
                        }
                    }
                    activeJobs.removeAll(toRemove);
                    
                    resetStreams(originalOut, originalErr, fileOut, fileErr);
                    continue;
                }

                resetStreams(originalOut, originalErr, fileOut, fileErr);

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
                    ProcessBuilder pb = new ProcessBuilder(argsList);
                    pb.directory(currentDirFile);
                    
                    if (redirectOutFile != null) {
                        File file = new File(redirectOutFile);
                        if (!file.isAbsolute()) {
                            file = new File(currentDirFile, redirectOutFile);
                        }
                        if (appendOut) {
                            pb.redirectOutput(ProcessBuilder.Redirect.appendTo(file));
                        } else {
                            pb.redirectOutput(file);
                        }
                    } else {
                        pb.redirectOutput(ProcessBuilder.Redirect.INHERIT);
                    }

                    if (redirectErrFile != null) {
                        File file = new File(redirectErrFile);
                        if (!file.isAbsolute()) {
                            file = new File(currentDirFile, redirectErrFile);
                        }
                        if (appendErr) {
                            pb.redirectError(ProcessBuilder.Redirect.appendTo(file));
                        } else {
                            pb.redirectError(file);
                        }
                    } else {
                        pb.redirectError(ProcessBuilder.Redirect.INHERIT);
                    }

                    Process process = pb.start();
                    if (runInBackground) {
                        int jobId = 1;
                        if (!activeJobs.isEmpty()) {
                            int maxId = 0;
                            for (BackgroundJob job : activeJobs) {
                                if (job.id > maxId) {
                                    maxId = job.id;
                                }
                            }
                            jobId = maxId + 1;
                        }
                        
                        System.out.println("[" + jobId + "] " + process.pid());
                        
                        StringBuilder fullCmdString = new StringBuilder();
                        for (int i = 0; i < argsList.size(); i++) {
                            fullCmdString.append(argsList.get(i));
                            if (i < argsList.size() - 1) {
                                fullCmdString.append(" ");
                            }
                        }
                        activeJobs.add(new BackgroundJob(jobId, process, fullCmdString.toString()));
                    } else {
                        process.waitFor();
                    }
                } else {
                    if (redirectErrFile != null) {
                        File file = new File(redirectErrFile);
                        if (!file.isAbsolute()) {
                            file = new File(currentDirFile, redirectErrFile);
                        }
                        if (file.getParentFile() != null && !file.getParentFile().exists()) {
                            file.getParentFile().mkdirs();
                        }
                        try (PrintStream ps = new PrintStream(new FileOutputStream(file, appendErr))) {
                            ps.println(command + ": command not found");
                        }
                    } else {
                        System.err.println(command + ": command not found");
                    }
                }
            } else {
                break;
            }
        }

        sc.close();
    }

    private static boolean isBuiltin(String command) {
        return command.equals("echo") || command.equals("type") || command.equals("pwd") || command.equals("cd") || command.equals("jobs");
    }

    private static void executeBuiltin(List<String> args, File currentDir) {
        String command = args.get(0);
        if (command.equals("echo")) {
            executeEcho(args);
        } else if (command.equals("type")) {
            executeType(args);
        } else if (command.equals("pwd")) {
            System.out.println(currentDir.getAbsolutePath());
        } else if (command.equals("cd")) {
            executeCd(args, currentDir);
        }
    }

    private static void executeEcho(List<String> argsList) {
        StringBuilder sb = new StringBuilder();
        for (int i = 1; i < argsList.size(); i++) {
            sb.append(argsList.get(i));
            if (i < argsList.size() - 1) {
                sb.append(" ");
            }
        }
        System.out.println(sb.toString());
    }

    private static void executeType(List<String> argsList) {
        if (argsList.size() < 2) {
            System.err.println("type: missing operand");
            return;
        }
        String arg = argsList.get(1);
        if (arg.equals("echo") || arg.equals("exit") || arg.equals("type") || arg.equals("pwd") || arg.equals("cd") || arg.equals("jobs")) {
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
                System.err.println(arg + ": not found");
            }
        }
    }

    private static File executeCd(List<String> argsList, File currentDirFile) {
        String targetPath = argsList.size() > 1 ? argsList.get(1) : "~";
        File targetDir;
        if (targetPath.equals("~")) {
            String homeEnv = System.getenv("HOME");
            targetDir = homeEnv != null ? new File(homeEnv) : currentDirFile;
        } else if (Paths.get(targetPath).isAbsolute()) {
            targetDir = new File(targetPath);
        } else {
            targetDir = new File(currentDirFile, targetPath);
        }
        if (targetDir.exists() && targetDir.isDirectory()) {
            try {
                return targetDir.getCanonicalFile();
            } catch (IOException e) {
                return targetDir;
            }
        } else {
            System.err.println("cd: " + targetPath + ": No such file or directory");
            return currentDirFile;
        }
    }

    private static void executeMultiStagePipeline(List<List<String>> stages, File currentDir) throws Exception {
        int numStages = stages.size();
        int numPipes = numStages - 1;

        PipedOutputStream[] pipedOutputs = new PipedOutputStream[numPipes];
        PipedInputStream[] pipedInputs = new PipedInputStream[numPipes];

        for (int i = 0; i < numPipes; i++) {
            pipedOutputs[i] = new PipedOutputStream();
            pipedInputs[i] = new PipedInputStream(pipedOutputs[i]);
        }

        PrintStream originalOut = System.out;
        InputStream originalIn = System.in;
        List<Thread> pipelineThreads = new ArrayList<>();
        List<Process> externalProcesses = new ArrayList<>();

        for (int i = 0; i < numStages; i++) {
            final int stageIdx = i;
            List<String> stageArgs = stages.get(stageIdx);

            Thread stageThread = new Thread(() -> {
                try {
                    InputStream stageInput = (stageIdx == 0) ? originalIn : pipedInputs[stageIdx - 1];
                    OutputStream stageOutput = (stageIdx == numStages - 1) ? originalOut : pipedOutputs[stageIdx];

                    if (isBuiltin(stageArgs.get(0))) {
                        if (stageIdx == numStages - 1) {
                            System.setIn(stageInput);
                            executeBuiltin(stageArgs, currentDir);
                        } else {
                            PrintStream ps = new PrintStream(stageOutput);
                            System.setOut(ps);
                            executeBuiltin(stageArgs, currentDir);
                            ps.flush();
                        }
                    } else {
                        ProcessBuilder pb = new ProcessBuilder(stageArgs);
                        pb.directory(currentDir);
                        pb.redirectError(ProcessBuilder.Redirect.INHERIT);

                        if (stageIdx == 0) {
                            pb.redirectInput(ProcessBuilder.Redirect.INHERIT);
                        }
                        if (stageIdx == numStages - 1) {
                            pb.redirectOutput(ProcessBuilder.Redirect.INHERIT);
                        }

                        Process process = pb.start();
                        synchronized (externalProcesses) {
                            externalProcesses.add(process);
                        }

                        Thread inputPump = null;
                        if (stageIdx > 0) {
                            inputPump = new Thread(() -> {
                                try (OutputStream procOut = process.getOutputStream()) {
                                    byte[] buffer = new byte[1024];
                                    int read;
                                    while ((read = stageInput.read(buffer)) != -1) {
                                        procOut.write(buffer, 0, read);
                                        procOut.flush();
                                    }
                                } catch (IOException e) {}
                            });
                            inputPump.start();
                        }

                        Thread outputPump = null;
                        if (stageIdx < numStages - 1) {
                            outputPump = new Thread(() -> {
                                try (InputStream procIn = process.getInputStream()) {
                                    byte[] buffer = new byte[1024];
                                    int read;
                                    while ((read = procIn.read(buffer)) != -1) {
                                        stageOutput.write(buffer, 0, read);
                                        stageOutput.flush();
                                    }
                                } catch (IOException e) {}
                            });
                            outputPump.start();
                        }

                        process.waitFor();
                        if (inputPump != null) inputPump.join();
                        if (outputPump != null) outputPump.join();
                    }
                } catch (Exception e) {
                } finally {
                    try {
                        if (stageIdx > 0) pipedInputs[stageIdx - 1].close();
                    } catch (IOException e) {}
                    try {
                        if (stageIdx < numStages - 1) pipedOutputs[stageIdx].close();
                    } catch (IOException e) {}
                }
            });

            pipelineThreads.add(stageThread);
            stageThread.start();
        }

        for (Thread thread : pipelineThreads) {
            thread.join();
        }

        System.setOut(originalOut);
        System.setIn(originalIn);
    }

    private static void reapCompletedJobs(boolean printOutput) {
        List<BackgroundJob> toRemove = new ArrayList<>();
        int totalJobsCount = activeJobs.size();

        for (int i = 0; i < totalJobsCount; i++) {
            BackgroundJob job = activeJobs.get(i);
            if (!job.process.isAlive()) {
                if (printOutput) {
                    String marker = " ";
                    if (i == totalJobsCount - 1) {
                        marker = "+";
                    } else if (i == totalJobsCount - 2) {
                        marker = "-";
                    }
                    System.out.println("[" + job.id + "]" + marker + "  Done                    " + job.commandStr);
                }
                toRemove.add(job);
            }
        }
        activeJobs.removeAll(toRemove);
    }

    private static void resetStreams(PrintStream originalOut, PrintStream originalErr, PrintStream fileOut, PrintStream fileErr) {
        System.setOut(originalOut);
        System.setErr(originalErr);
        if (fileOut != null) {
            fileOut.close();
        }
        if (fileErr != null) {
            fileErr.close();
        }
    }

    private static List<String> parseArguments(String input) {
        List<String> tokens = new ArrayList<>();
        StringBuilder currentToken = new StringBuilder();
        boolean inSingleQuotes = false;
        boolean inDoubleQuotes = false;
        boolean hasContent = false;
        boolean isEscaped = false;

        for (int i = 0; i < input.length(); i++) {
            char c = input.charAt(i);

            if (isEscaped) {
                currentToken.append(c);
                isEscaped = false;
                hasContent = true;
            } else if (c == '\\' && !inSingleQuotes) {
                if (inDoubleQuotes) {
                    if (i + 1 < input.length()) {
                        char nextChar = input.charAt(i + 1);
                        if (nextChar == '"' || nextChar == '\\' || nextChar == '$' || nextChar == '`') {
                            isEscaped = true;
                        } else {
                            currentToken.append(c);
                            hasContent = true;
                        }
                    } else {
                        currentToken.append(c);
                        hasContent = true;
                    }
                } else {
                    isEscaped = true;
                }
            } else if (c == '\'' && !inDoubleQuotes) {
                inSingleQuotes = !inSingleQuotes;
                hasContent = true;
            } else if (c == '"' && !inSingleQuotes) {
                inDoubleQuotes = !inDoubleQuotes;
                hasContent = true;
            } else if (Character.isWhitespace(c) && !inSingleQuotes && !inDoubleQuotes) {
                if (currentToken.length() > 0 || hasContent) {
                    tokens.add(currentToken.toString());
                    currentToken.setLength(0);
                    hasContent = false;
                }
            } else {
                currentToken.append(c);
                hasContent = true;
            }
        }

        if (currentToken.length() > 0 || hasContent) {
            tokens.add(currentToken.toString());
        }

        return tokens;
    }
}