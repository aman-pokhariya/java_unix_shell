import java.io.BufferedWriter;
import java.io.File;
import java.io.FileWriter;
import java.io.IOException;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Scanner;

public class Main {
    static ArrayList<Job> jobs = new ArrayList<>();
    static final ArrayList<String> BUILTINS = new ArrayList<>(Arrays.asList(
        "exit", "type", "echo", "pwd", "cd", "jobs"
    ));
    static final String SHELL_LAUNCHER = Paths.get("your_program.sh").toAbsolutePath().normalize().toString();

    static class Job {
        int jobNumber;
        long pid;
        String command;
        String status;
        Process process;

        Job(int jobNumber, long pid, String command, String status, Process process){
            this.jobNumber = jobNumber;
            this.pid = pid;
            this.command = command;
            this.status = status;
            this.process = process;
        }
    }

    static class ParsedCommand {
        String[] command;
        String outputFile;
        String errorFile;
        boolean appendOutput = false;
        boolean appendError = false;
        boolean background = false;

        ParsedCommand(String[] tokens){
            ArrayList<String> tmpTokens = new ArrayList<>();
            tmpTokens.addAll(Arrays.asList(tokens));

            if(!tmpTokens.isEmpty() && tmpTokens.get(tmpTokens.size() - 1).equals("&")){
                this.background = true;
                tmpTokens.remove(tmpTokens.size() - 1);
            }

            ArrayList<String> cmdTokens = new ArrayList<>();
            for(int i = 0; i < tmpTokens.size(); i++){
                String token = tmpTokens.get(i);
                if(token.equals(">") || token.equals("1>")){
                    if(i + 1 < tmpTokens.size()){
                        this.outputFile = tmpTokens.get(i + 1);
                        this.appendOutput = false;
                        i++;
                    }
                } else if(token.equals(">>") || token.equals("1>>")){
                    if(i + 1 < tmpTokens.size()){
                        this.outputFile = tmpTokens.get(i + 1);
                        this.appendOutput = true;
                        i++;
                    }
                } else if(token.equals("2>")){
                    if(i + 1 < tmpTokens.size()){
                        this.errorFile = tmpTokens.get(i + 1);
                        this.appendError = false;
                        i++;
                    }
                } else if(token.equals("2>>")){
                    if(i + 1 < tmpTokens.size()){
                        this.errorFile = tmpTokens.get(i + 1);
                        this.appendError = true;
                        i++;
                    }
                } else {
                    cmdTokens.add(token);
                }
            }

            this.command = cmdTokens.toArray(new String[0]);
        }
    }

    public static File getExecutable(String cmd){
        String path = System.getenv("PATH");
        if(path == null || path.isEmpty()){
            return null;
        }

        String[] directories = path.split(File.pathSeparator);
        for(String dir : directories){
            File file = new File(dir, cmd);
            if(file.exists() && file.isFile() && file.canExecute()){
                return file;
            }
        }
        return null;
    }

    public static int getNextJobNumber(){
        if(jobs.isEmpty()){
            return 1;
        }

        int maxJobNumber = 0;
        for(Job job : jobs){
            if(job.jobNumber > maxJobNumber){
                maxJobNumber = job.jobNumber;
            }
        }
        return maxJobNumber + 1;
    }

    public static boolean containsPipe(String[] tokens){
        for(String t : tokens){
            if(t.equals("|")){
                return true;
            }
        }
        return false;
    }

    public static ArrayList<String[]> splitByPipe(String[] tokens){
        ArrayList<String[]> segments = new ArrayList<>();
        ArrayList<String> currentSegment = new ArrayList<>();
        for(String t : tokens){
            if(t.equals("|")){
                if(!currentSegment.isEmpty()){
                    segments.add(currentSegment.toArray(new String[0]));
                    currentSegment.clear();
                }
            } else {
                currentSegment.add(t);
            }
        }
        if(!currentSegment.isEmpty()){
            segments.add(currentSegment.toArray(new String[0]));
        }
        return segments;
    }

    public static boolean isBuiltin(String cmd){
        return BUILTINS.contains(cmd);
    }

    public static String getTypeOutput(String target){
        if(isBuiltin(target)){
            return target + " is a shell builtin";
        }

        File executable = getExecutable(target);
        if(executable != null){
            return target + " is " + executable.getAbsolutePath();
        }

        return target + ": not found";
    }

    public static void reapJobs(boolean printActive){
        ArrayList<Job> activeJobs = new ArrayList<>();
        for(int i = 0; i < jobs.size(); i++){
            Job job = jobs.get(i);
            String marker;
            if(i == jobs.size() - 1) marker = "+";
            else if(i == jobs.size() - 2) marker = "-";
            else marker = " ";

            if(!job.process.isAlive()){
                job.status = "Done";
                String statusField = String.format("%-24s", job.status);
                String cmdStr = job.command;
                if(cmdStr.endsWith(" &")) cmdStr = cmdStr.substring(0, cmdStr.length() - 2);
                System.out.println("[" + job.jobNumber + "]" + marker + "  " + statusField + cmdStr);
            } else {
                if(printActive){
                    String statusField = String.format("%-24s", job.status);
                    System.out.println("[" + job.jobNumber + "]" + marker + "  " + statusField + job.command);
                }
                activeJobs.add(job);
            }
        }
        jobs = activeJobs;
    }

    public static String[] tokenize(String input){
        ArrayList<String> tokens = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        char quoteChar = 0;

        for(int i = 0; i < input.length(); i++){
            char c = input.charAt(i);
            if(quoteChar != 0){
                if(c == quoteChar){
                    quoteChar = 0;
                } else if(quoteChar == '"' && c == '\\' && i + 1 < input.length()){
                    char next = input.charAt(i + 1);
                    if(next == '"' || next == '\\'){
                        current.append(next);
                        i++;
                    } else {
                        current.append(c);
                    }
                } else {
                    current.append(c);
                }
            } else {
                if(c == '\\'){
                    if(i + 1 < input.length()){
                        current.append(input.charAt(i + 1));
                        i++;
                    }
                } else if(c == '\'' || c == '"'){
                    quoteChar = c;
                } else if(Character.isWhitespace(c)){
                    if(current.length() > 0){
                        tokens.add(current.toString());
                        current.setLength(0);
                    }
                } else {
                    current.append(c);
                }
            }
        }

        if(current.length() > 0){
            tokens.add(current.toString());
        }

        return tokens.toArray(new String[0]);
    }

    public static ProcessBuilder createPipelineProcessBuilder(String[] commandTokens){
        List<String> invocation = new ArrayList<>();

        if(isBuiltin(commandTokens[0])){
            invocation.add(SHELL_LAUNCHER);
            invocation.add("-c");
            invocation.add(String.join(" ", commandTokens));
        } else {
            File executable = getExecutable(commandTokens[0]);
            invocation.add(executable != null ? executable.getAbsolutePath() : commandTokens[0]);
            for(int i = 1; i < commandTokens.length; i++){
                invocation.add(commandTokens[i]);
            }
        }

        ProcessBuilder pb = new ProcessBuilder(invocation);
        pb.directory(new File(System.getProperty("user.dir")));
        return pb;
    }

    public static void executePipeline(ArrayList<String[]> segments, boolean background)
        throws IOException, InterruptedException {
        if(segments == null || segments.isEmpty()){
            return;
        }

        List<ProcessBuilder> builders = new ArrayList<>();
        ArrayList<String> renderedSegments = new ArrayList<>();

        for(String[] segment : segments){
            ParsedCommand pc = new ParsedCommand(segment);
            if(pc.command.length == 0){
                continue;
            }

            builders.add(createPipelineProcessBuilder(pc.command));
            renderedSegments.add(String.join(" ", pc.command));
        }

        if(builders.isEmpty()){
            return;
        }

        builders.get(0).redirectInput(ProcessBuilder.Redirect.INHERIT);
        builders.get(builders.size() - 1).redirectOutput(ProcessBuilder.Redirect.INHERIT);
        builders.get(builders.size() - 1).redirectError(ProcessBuilder.Redirect.INHERIT);

        List<Process> processes = ProcessBuilder.startPipeline(builders);
        Process finalProcess = processes.get(processes.size() - 1);

        if(background){
            int jobNumber = getNextJobNumber();
            long pid = finalProcess.pid();
            jobs.add(new Job(jobNumber, pid, String.join(" | ", renderedSegments) + " &", "Running", finalProcess));
            System.out.println("[" + jobNumber + "] " + pid);
        } else {
            finalProcess.waitFor();
        }
    }

    public static void executeCommandLine(String input) throws Exception {
        String[] tokens = tokenize(input);
        if(tokens.length == 0){
            return;
        }

        if(containsPipe(tokens)){
            boolean background = false;
            if(tokens[tokens.length - 1].equals("&")){
                background = true;
                tokens = Arrays.copyOf(tokens, tokens.length - 1);
            }

            ArrayList<String[]> segments = splitByPipe(tokens);
            if(!segments.isEmpty()){
                executePipeline(segments, background);
            }
            return;
        }

        String cmd = tokens[0];
        if(cmd.equals("exit")){
            System.exit(0);
        } else if(cmd.equals("pwd")){
            System.out.println(System.getProperty("user.dir"));
        } else if(cmd.equals("type")){
            if(tokens.length < 2){
                return;
            }
            System.out.println(getTypeOutput(tokens[1]));
        } else if(cmd.equals("echo")){
            ParsedCommand pc = new ParsedCommand(tokens);
            String output = String.join(" ", Arrays.copyOfRange(pc.command, 1, pc.command.length));

            if(pc.outputFile != null){
                try(FileWriter fw = new FileWriter(pc.outputFile, pc.appendOutput);
                    BufferedWriter bw = new BufferedWriter(fw)){
                    bw.write(output);
                    bw.newLine();
                } catch (IOException e){
                    System.out.println("Error writing to file: " + e.getMessage());
                }
            } else {
                System.out.println(output);
            }

            if(pc.errorFile != null){
                try(FileWriter fw = new FileWriter(pc.errorFile, pc.appendError);
                    BufferedWriter bw = new BufferedWriter(fw)){
                } catch (IOException e){
                    System.out.println("Error creating error file: " + e.getMessage());
                }
            }
        } else if(cmd.equals("cd")){
            if(tokens.length < 2){
                return;
            }

            String target = tokens[1];
            File dir;
            if(target.equals("~") || target.startsWith("~/")){
                String home = System.getenv("HOME");
                if(home == null || home.isEmpty()){
                    System.out.println("cd: " + target + ": No such file or directory");
                    return;
                }
                String homePath = target.equals("~") ? home : home + target.substring(1);
                dir = new File(homePath);
            } else {
                dir = new File(target);
                if(!dir.isAbsolute()){
                    dir = new File(System.getProperty("user.dir"), target);
                }
            }

            if(dir.exists() && dir.isDirectory()){
                try {
                    System.setProperty("user.dir", dir.getCanonicalPath());
                } catch (IOException e) {
                    System.out.println("cd: " + target + ": No such file or directory");
                }
            } else {
                System.out.println("cd: " + target + ": No such file or directory");
            }
        } else if(cmd.equals("jobs")){
            reapJobs(true);
        } else {
            ParsedCommand pc = new ParsedCommand(tokens);
            if(pc.command.length == 0){
                return;
            }

            if(getExecutable(pc.command[0]) != null){
                ProcessBuilder pb = new ProcessBuilder(pc.command);
                pb.directory(new File(System.getProperty("user.dir")));

                if(pc.outputFile != null){
                    File outFile = new File(pc.outputFile);
                    if(pc.appendOutput){
                        pb.redirectOutput(ProcessBuilder.Redirect.appendTo(outFile));
                    } else {
                        pb.redirectOutput(ProcessBuilder.Redirect.to(outFile));
                    }
                }

                if(pc.errorFile != null){
                    File errFile = new File(pc.errorFile);
                    if(pc.appendError){
                        pb.redirectError(ProcessBuilder.Redirect.appendTo(errFile));
                    } else {
                        pb.redirectError(ProcessBuilder.Redirect.to(errFile));
                    }
                }

                if(pc.background){
                    if(pc.outputFile == null){
                        pb.redirectOutput(ProcessBuilder.Redirect.INHERIT);
                    }
                    if(pc.errorFile == null){
                        pb.redirectError(ProcessBuilder.Redirect.INHERIT);
                    }
                }

                Process process = pb.start();

                if(pc.background){
                    int jobNumber = getNextJobNumber();
                    long pid = process.pid();
                    String cmdStr = String.join(" ", pc.command);
                    if(!cmdStr.isEmpty()) cmdStr = cmdStr + " &";
                    Job job = new Job(jobNumber, pid, cmdStr, "Running", process);
                    jobs.add(job);
                    System.out.println("[" + jobNumber + "] " + pid);
                } else {
                    if(pc.outputFile == null){
                        Thread outThread = new Thread(() -> {
                            try {
                                process.getInputStream().transferTo(System.out);
                            } catch (Exception e) {
                            }
                        });
                        outThread.start();
                        try {
                            outThread.join();
                        } catch (InterruptedException e) {
                        }
                    }

                    if(pc.errorFile == null){
                        Thread errThread = new Thread(() -> {
                            try {
                                process.getErrorStream().transferTo(System.out);
                            } catch (Exception e) {
                            }
                        });
                        errThread.start();
                        try {
                            errThread.join();
                        } catch (InterruptedException e) {
                        }
                    }

                    process.waitFor();
                }
            } else {
                System.out.println(input + ": command not found");
            }
        }
    }

    public static void main(String[] args) throws Exception {
        if(args.length >= 2 && args[0].equals("-c")){
            executeCommandLine(args[1]);
            return;
        }

        Scanner sc = new Scanner(System.in);
        while(true){
            reapJobs(false);
            System.out.print("$ ");
            if(!sc.hasNextLine()){
                break;
            }
            String input = sc.nextLine();
            executeCommandLine(input);
        }
    }
}
