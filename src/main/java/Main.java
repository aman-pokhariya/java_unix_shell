import java.util.Scanner;
import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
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
                if(target.equals("exit") || target.equals("type") || target.equals("echo") || target.equals("pwd")){
                    System.out.println(target + " is a shell builtin");
                }else if(getExecutable(target) != null){
                    System.out.println(target + " is " + getExecutable(target).getAbsolutePath());
                }else{
                    System.out.println(target + ": not found");
                }
            } else if(cmd.equals("echo")){
                String output = String.join(" ", Arrays.copyOfRange(tokens, 1, tokens.length));
                System.out.println(output);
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
            } else {
                if(getExecutable(cmd) != null){
                    Process process = Runtime.getRuntime().exec(tokens, null, new File(System.getProperty("user.dir")));
                    process.getInputStream().transferTo(System.out);
                    process.waitFor();
                }else{
                    System.out.println(input + ": command not found");
                }
            }
        }


    }
}
