import java.util.Scanner;
import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.io.FileWriter;
import java.io.BufferedWriter;
import java.io.FileOutputStream;
import java.io.OutputStream;

public class Main {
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

        ParsedCommand(String[] tokens){
            ArrayList<String> cmdTokens = new ArrayList<>();
            this.outputFile = null;
            this.errorFile = null;

            for(int i = 0; i < tokens.length; i++){
                if(tokens[i].equals(">") || tokens[i].equals("1>")){
                    if(i + 1 < tokens.length){
                        this.outputFile = tokens[i + 1];
                        this.appendOutput = false;
                        i++;
                    }
                } else if(tokens[i].equals(">>") || tokens[i].equals("1>>")){
                    if(i + 1 < tokens.length){
                        this.outputFile = tokens[i + 1];
                        this.appendOutput = true;
                        i++;
                    }
                } else if(tokens[i].equals("2>")){
                    if(i + 1 < tokens.length){
                        this.errorFile = tokens[i + 1];
                        this.appendError = false;
                        i++;
                    }
                } else if(tokens[i].equals("2>>")){
                    if(i + 1 < tokens.length){
                        this.errorFile = tokens[i + 1];
                        this.appendError = true;
                        i++;
                    }
                } else {
                    cmdTokens.add(tokens[i]);
                }
            }

            this.command = cmdTokens.toArray(new String[0]);
        }
    }

    public static void main(String[] args) throws Exception {
        // TODO: Uncomment the code below to pass the first stage
        Scanner sc = new Scanner(System.in);

        while(true){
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
                // Empty implementation - will be filled in later
            } else {
                ParsedCommand pc = new ParsedCommand(tokens);
                if(pc.command.length == 0){
                    continue;
                }
                
                if(getExecutable(pc.command[0]) != null){
                    ProcessBuilder pb = new ProcessBuilder(pc.command);
                    pb.directory(new File(System.getProperty("user.dir")));
                    
                    Process process = pb.start();
                    
                    // Handle stdout (redirect to file if needed)
                    Thread outThread = new Thread(() -> {
                        try {
                            OutputStream out = pc.outputFile != null ? 
                                new FileOutputStream(pc.outputFile, pc.appendOutput) : System.out;
                            process.getInputStream().transferTo(out);
                            if(pc.outputFile != null){
                                out.close();
                            }
                        } catch (Exception e) {}
                    });
                    
                    // Handle stderr (redirect to file if 2>, otherwise to stdout)
                    Thread errThread = new Thread(() -> {
                        try {
                            OutputStream err = pc.errorFile != null ? 
                                new FileOutputStream(pc.errorFile, pc.appendError) : System.out;
                            process.getErrorStream().transferTo(err);
                            if(pc.errorFile != null){
                                err.close();
                            }
                        } catch (Exception e) {}
                    });
                    
                    outThread.start();
                    errThread.start();
                    
                    process.waitFor();
                    try {
                        outThread.join();
                        errThread.join();
                    } catch (InterruptedException e) {}
                }else{
                    System.out.println(input + ": command not found");
                }
            }
        }


    }
}
