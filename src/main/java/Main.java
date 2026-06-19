import java.util.Scanner;
import java.io.File;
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
    public static void main(String[] args) throws Exception {
        // TODO: Uncomment the code below to pass the first stage
        Scanner sc = new Scanner(System.in);

        while(true){
            System.out.print("$ ");
            String input = sc.nextLine();
            if(input.equals("exit")){
                break;
            }else if(input.equals("pwd")){
                System.out.println(System.getProperty("user.dir"));
            }else if(input.startsWith("type ")){
                String cmd = input.substring(5);
                if(cmd.equals("exit") || cmd.equals("type") || cmd.equals("echo") || cmd.equals("pwd")){
                    System.out.println(cmd + " is a shell builtin");
                }else if(getExecutable(cmd) != null){
                    System.out.println(cmd + " is " + getExecutable(cmd).getAbsolutePath());
                }else{
                    System.out.println(cmd + ": not found");
                }
            }else if(input.startsWith("echo ")){
                System.out.println(input.substring(5));
            }else if(input.startsWith("cd ")){
                String target = input.substring(3);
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
            }else{
                String cmd = input.split(" ")[0];
                if(getExecutable(cmd) != null){
                    Process process =
                    Runtime.getRuntime().exec(input.split(" "));
                    process.getInputStream().transferTo(System.out);
                    process.waitFor();
                }else{
                    System.out.println(input + ": command not found");
                }
            }
        }


    }
}
