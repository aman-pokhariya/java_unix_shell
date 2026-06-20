import java.util.Scanner;
import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.io.FileWriter;
import java.io.BufferedWriter;
import java.io.FileOutputStream;
import java.io.OutputStream;

public class Main {
    static int nextJobNumber = 1;
    static ArrayList<Job> jobs = new ArrayList<>();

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

    // Reap completed jobs and optionally print Done lines (removes jobs from table)
    public static void reapJobs(boolean printDone){
        ArrayList<Job> snapshot = new ArrayList<>(jobs);
        ArrayList<Job> toRemove = new ArrayList<>();
        for(int i = 0; i < snapshot.size(); i++){
            Job job = snapshot.get(i);
            if(job.process.isAlive()) continue;
            if(printDone){
                String marker;
                if(i == snapshot.size() - 1) marker = "+";
                else if(i == snapshot.size() - 2) marker = "-";
                else marker = " ";
                String statusField = String.format("%-24s", "Done");
                String cmdStr = job.command;
                if(cmdStr.endsWith(" &")) cmdStr = cmdStr.substring(0, cmdStr.length() - 2);
                System.out.println("[" + job.jobNumber + "]" + marker + "  " + statusField + cmdStr);
            }
            toRemove.add(job);
        }
        for(Job r : toRemove){
            jobs.remove(r);
        }
    }

    public static void main(String[] args) throws Exception {
        // TODO: Uncomment the code below to pass the first stage
        Scanner sc = new Scanner(System.in);

        while(true){
            reapJobs(true);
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
                if(target.equals("exit") || target.equals("type") || target.equals("echo") || target.equals("pwd") || target.equals("cd") || target.equals("jobs")){
                    System.out.println(target + " is a shell builtin");
                }else if(getExecutable(target) != null){
                    System.out.println(target + " is " + getExecutable(target).getAbsolutePath());
                }else{
                    System.out.println(target + ": not found");
                }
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
                reapJobs(false);
                // List only currently alive background jobs
                ArrayList<Job> alive = new ArrayList<>();
                for(Job j : jobs){
                    if(j.process.isAlive()) alive.add(j);
                }
                for(int i = 0; i < alive.size(); i++){
                    Job job = alive.get(i);
                    String marker;
                    if(i == alive.size() - 1){
                        marker = "+";
                    } else if(alive.size() > 2 && i == alive.size() - 2){
                        marker = "-";
                    } else {
                        marker = " ";
                    }
                    String statusField = String.format("%-24s", "Running");
                    System.out.println("[" + job.jobNumber + "]" + marker + "  " + statusField + job.command);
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
                        int jobNumber = nextJobNumber++;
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
