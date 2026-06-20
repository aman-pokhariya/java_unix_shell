import java.util.Scanner;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.io.FileWriter;
import java.io.BufferedWriter;
import java.io.FileOutputStream;
import java.io.OutputStream;
import java.io.ByteArrayOutputStream;

public class Main {
    static ArrayList<Job> jobs = new ArrayList<>();
    static final ArrayList<String> BUILTINS = new ArrayList<>(Arrays.asList(
        "exit", "type", "echo", "pwd", "cd", "jobs"
    ));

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

    public static File getExecutable(String cmd){
        String path = System.getenv("PATH");
        String[] directories = path.split(File.pathSeparator);

        for(String dir : directories){
            File file = new File(dir, cmd   );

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

    static class CommandResult {
        byte[] stdout;
        byte[] stderr;

        CommandResult(byte[] stdout, byte[] stderr){
            this.stdout = stdout;
            this.stderr = stderr;
        }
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

    public static byte[] captureStream(java.io.InputStream stream) throws IOException {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        stream.transferTo(output);
        return output.toByteArray();
    }

    public static void writeBytesToFile(String filePath, byte[] data, boolean append) throws IOException {
        try(FileOutputStream fos = new FileOutputStream(filePath, append)){
            fos.write(data);
        }
    }

    public static CommandResult executeBuiltinCommand(ParsedCommand pc){
        ByteArrayOutputStream stdout = new ByteArrayOutputStream();
        ByteArrayOutputStream stderr = new ByteArrayOutputStream();

        if(pc.command.length == 0){
            return new CommandResult(stdout.toByteArray(), stderr.toByteArray());
        }

        String cmd = pc.command[0];
        if(cmd.equals("echo")){
            stdout.writeBytes((String.join(" ", Arrays.copyOfRange(pc.command, 1, pc.command.length)) + System.lineSeparator()).getBytes());
        } else if(cmd.equals("pwd")){
            stdout.writeBytes((System.getProperty("user.dir") + System.lineSeparator()).getBytes());
        } else if(cmd.equals("type")){
            if(pc.command.length >= 2){
                stdout.writeBytes((getTypeOutput(pc.command[1]) + System.lineSeparator()).getBytes());
            }
        } else if(cmd.equals("cd")){
            if(pc.command.length < 2){
                return new CommandResult(stdout.toByteArray(), stderr.toByteArray());
            }

            String target = pc.command[1];
            File dir;
            if(target.equals("~") || target.startsWith("~/")){
                String home = System.getenv("HOME");
                if(home == null || home.isEmpty()){
                    stderr.writeBytes(("cd: " + target + ": No such file or directory" + System.lineSeparator()).getBytes());
                    return new CommandResult(stdout.toByteArray(), stderr.toByteArray());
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
                } catch (java.io.IOException e) {
                    stderr.writeBytes(("cd: " + target + ": No such file or directory" + System.lineSeparator()).getBytes());
                }
            } else {
                stderr.writeBytes(("cd: " + target + ": No such file or directory" + System.lineSeparator()).getBytes());
            }
        } else if(cmd.equals("jobs")){
            ByteArrayOutputStream buffer = new ByteArrayOutputStream();
            for(int i = 0; i < jobs.size(); i++){
                Job job = jobs.get(i);
                if(!job.process.isAlive()){
                    continue;
                }

                String marker;
                if(i == jobs.size() - 1) marker = "+";
                else if(i == jobs.size() - 2) marker = "-";
                else marker = " ";

                String statusField = String.format("%-24s", job.status);
                String line = "[" + job.jobNumber + "]" + marker + "  " + statusField + job.command + System.lineSeparator();
                buffer.writeBytes(line.getBytes());
            }
            stdout.writeBytes(buffer.toByteArray());
        }

        return new CommandResult(stdout.toByteArray(), stderr.toByteArray());
    }

    public static CommandResult executeExternalCommand(ParsedCommand pc, byte[] stdinData)
        throws IOException, InterruptedException {
        ProcessBuilder pb = new ProcessBuilder(pc.command);
        pb.directory(new File(System.getProperty("user.dir")));
        Process process = pb.start();

        try(OutputStream processInput = process.getOutputStream()){
            if(stdinData != null && stdinData.length > 0){
                processInput.write(stdinData);
            }
        }

        byte[] stdout = captureStream(process.getInputStream());
        byte[] stderr = captureStream(process.getErrorStream());
        process.waitFor();
        return new CommandResult(stdout, stderr);
    }

    public static void executePipeline(ArrayList<String[]> segments, boolean background)
        throws IOException, InterruptedException {
        if(segments == null || segments.isEmpty()){
            return;
        }

        if(background){
            ArrayList<String> renderedSegments = new ArrayList<>();
            for(String[] segment : segments){
                if(segment != null && segment.length > 0){
                    renderedSegments.add(String.join(" ", segment));
                }
            }
            if(renderedSegments.isEmpty()){
                return;
            }

            String pipelineCommand = String.join(" | ", renderedSegments);
            ProcessBuilder pb = new ProcessBuilder("sh", "-c", pipelineCommand);
            pb.directory(new File(System.getProperty("user.dir")));
            pb.redirectOutput(ProcessBuilder.Redirect.INHERIT);
            pb.redirectError(ProcessBuilder.Redirect.INHERIT);
            Process process = pb.start();
            int jobNumber = getNextJobNumber();
            long pid = process.pid();
            jobs.add(new Job(jobNumber, pid, pipelineCommand + " &", "Running", process));
            System.out.println("[" + jobNumber + "] " + pid);
            return;
        }

        byte[] pipelineInput = new byte[0];
        byte[] finalStdout = new byte[0];
        byte[] finalStderr = new byte[0];
        ParsedCommand finalCommand = null;

        for(String[] segment : segments){
            ParsedCommand pc = new ParsedCommand(segment);
            if(pc.command.length == 0){
                continue;
            }

            CommandResult result;
            if(isBuiltin(pc.command[0])){
                result = executeBuiltinCommand(pc);
            } else if(getExecutable(pc.command[0]) != null){
                result = executeExternalCommand(pc, pipelineInput);
            } else {
                result = new CommandResult(
                    new byte[0],
                    (pc.command[0] + ": command not found" + System.lineSeparator()).getBytes()
                );
            }

            pipelineInput = result.stdout;
            finalStdout = result.stdout;
            finalStderr = result.stderr;
            finalCommand = pc;
        }

        if(finalCommand == null){
            return;
        }

        if(finalCommand.outputFile != null){
            writeBytesToFile(finalCommand.outputFile, finalStdout, finalCommand.appendOutput);
        } else if(finalStdout.length > 0){
            System.out.write(finalStdout);
            System.out.flush();
        }

        if(finalCommand.errorFile != null){
            writeBytesToFile(finalCommand.errorFile, finalStderr, finalCommand.appendError);
        } else if(finalStderr.length > 0){
            System.out.write(finalStderr);
            System.out.flush();
        }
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

    static class ParsedCommand {
        String[] command;
        String outputFile;
        String errorFile;
        boolean appendOutput = false;
        boolean appendError = false;
        boolean background = false;

        ParsedCommand(String[] tokens){
            ArrayList<String> tmpTokens = new ArrayList<>();
            for(String t : tokens){
                tmpTokens.add(t);
            }
            
            // Check for & at the end
            if(tmpTokens.size() > 0 && tmpTokens.get(tmpTokens.size() - 1).equals("&")){
                this.background = true;
                tmpTokens.remove(tmpTokens.size() - 1);
            }
            
            ArrayList<String> cmdTokens = new ArrayList<>();
            this.outputFile = null;
            this.errorFile = null;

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

    // Reap completed jobs and optionally print active jobs while removing terminated jobs.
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

    public static void main(String[] args) throws Exception {
        // TODO: Uncomment the code below to pass the first stage
        Scanner sc = new Scanner(System.in);

        while(true){
            reapJobs(false);
            System.out.print("$ ");
            String input = sc.nextLine();

            String[] tokens = tokenize(input);
            if(tokens.length == 0){
                continue;
            }

            String cmd = tokens[0];
            if(cmd.equals("exit")){
                break;
            } else if(cmd.equals("pwd")){
                System.out.println(System.getProperty("user.dir"));
            } else if(cmd.equals("type")){
                if(tokens.length < 2){
                    continue;
                }
                String target = tokens[1];
                System.out.println(getTypeOutput(target));
            } else if(cmd.equals("echo")){
                ParsedCommand pc = new ParsedCommand(tokens);
                String output = String.join(" ", Arrays.copyOfRange(pc.command, 1, pc.command.length));
                
                if(pc.outputFile != null){
                    try(FileWriter fw = new FileWriter(pc.outputFile, pc.appendOutput);
                        BufferedWriter bw = new BufferedWriter(fw)){
                        bw.write(output);
                        bw.newLine();
                    } catch (java.io.IOException e){
                        System.out.println("Error writing to file: " + e.getMessage());
                    }
                } else {
                    System.out.println(output);
                }
                
                // Create error file even though echo doesn't produce stderr
                if(pc.errorFile != null){
                    try(FileWriter fw = new FileWriter(pc.errorFile, pc.appendError);
                        BufferedWriter bw = new BufferedWriter(fw)){
                        // Write nothing - just create the file
                    } catch (java.io.IOException e){
                        System.out.println("Error creating error file: " + e.getMessage());
                    }
                }
            } else if(cmd.equals("cd")){
                if(tokens.length < 2){
                    continue;
                }
                String target = tokens[1];
                File dir;
                if(target.equals("~") || target.startsWith("~/")){
                    String home = System.getenv("HOME");
                    if(home == null || home.isEmpty()){
                        System.out.println("cd: " + target + ": No such file or directory");
                        continue;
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
                    } catch (java.io.IOException e) {
                        System.out.println("cd: " + target + ": No such file or directory");
                    }
                } else {
                    System.out.println("cd: " + target + ": No such file or directory");
                }
            } else if(cmd.equals("jobs")){
                reapJobs(true);
            
            } else if(containsPipe(tokens)){
                // Handle pipeline
                boolean background = false;
                if(tokens.length > 0 && tokens[tokens.length - 1].equals("&")){
                    background = true;
                    tokens = Arrays.copyOf(tokens, tokens.length - 1);
                }
                ArrayList<String[]> segments = splitByPipe(tokens);
                if(!segments.isEmpty()){
                    try {
                        executePipeline(segments, background);
                    } catch (Exception e) {
                        System.out.println("Error executing pipeline: " + e.getMessage());
                    }
                }
            
            } else {
                ParsedCommand pc = new ParsedCommand(tokens);
                if(pc.command.length == 0){
                    continue;
                }
                
                if(getExecutable(pc.command[0]) != null){
                    ProcessBuilder pb = new ProcessBuilder(pc.command);
                    pb.directory(new File(System.getProperty("user.dir")));
                    
                    // Apply output redirection
                    if(pc.outputFile != null){
                        File outFile = new File(pc.outputFile);
                        if(pc.appendOutput){
                            pb.redirectOutput(ProcessBuilder.Redirect.appendTo(outFile));
                        } else {
                            pb.redirectOutput(ProcessBuilder.Redirect.to(outFile));
                        }
                    }
                    
                    // Apply error redirection
                    if(pc.errorFile != null){
                        File errFile = new File(pc.errorFile);
                        if(pc.appendError){
                            pb.redirectError(ProcessBuilder.Redirect.appendTo(errFile));
                        } else {
                            pb.redirectError(ProcessBuilder.Redirect.to(errFile));
                        }
                    }

                    // For background jobs, inherit any stdio streams that were not explicitly redirected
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
                        // build command string for jobs listing
                        String cmdStr = String.join(" ", pc.command);
                        if(!cmdStr.isEmpty()) cmdStr = cmdStr + " &";
                        Job job = new Job(jobNumber, pid, cmdStr, "Running", process);
                        jobs.add(job);
                        System.out.println("[" + jobNumber + "] " + pid);
                    } else {
                        // For foreground, handle output streams for real-time display if not redirected
                        if(pc.outputFile == null){
                            Thread outThread = new Thread(() -> {
                                try {
                                    process.getInputStream().transferTo(System.out);
                                } catch (Exception e) {}
                            });
                            outThread.start();
                            try {
                                outThread.join();
                            } catch (InterruptedException e) {}
                        }
                        
                        if(pc.errorFile == null){
                            Thread errThread = new Thread(() -> {
                                try {
                                    process.getErrorStream().transferTo(System.out);
                                } catch (Exception e) {}
                            });
                            errThread.start();
                            try {
                                errThread.join();
                            } catch (InterruptedException e) {}
                        }
                        
                        process.waitFor();
                    }
                }else{
                    System.out.println(input + ": command not found");
                }
            }
        }


    }
}
