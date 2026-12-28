package in.forgesoft.forgeboard.service;
import org.springframework.beans.factory.annotation.Value; import org.springframework.stereotype.Service; import org.springframework.web.multipart.MultipartFile;
import java.io.IOException; import java.nio.file.*; import java.util.Locale; import java.util.Set; import java.util.UUID;
@Service public class PrivateFileStorage {
 private final Path root; private static final Set<String> ALLOWED=Set.of("png","jpg","jpeg","webp","pdf","doc","docx","xls","xlsx","txt","csv","mp4","mov");
 public PrivateFileStorage(@Value("${app.upload-dir:./data/uploads}") String dir){root=Paths.get(dir).toAbsolutePath().normalize();}
 public StoredFile save(MultipartFile file)throws IOException{if(file==null||file.isEmpty())throw new IllegalArgumentException("Choose a file first.");if(file.getSize()>20L*1024*1024)throw new IllegalArgumentException("Files must be 20 MB or smaller.");String raw=(file.getOriginalFilename()==null?"upload":file.getOriginalFilename()).replace("\\","/");String original=Paths.get(raw).getFileName().toString();String ext="";int dot=original.lastIndexOf('.');if(dot>=0)ext=original.substring(dot+1).toLowerCase(Locale.ROOT);if(!ALLOWED.contains(ext))throw new IllegalArgumentException("This file type is not allowed.");String type=file.getContentType()==null?"application/octet-stream":file.getContentType();if(type.equals("application/x-msdownload")||type.equals("application/x-sh")||type.equals("text/html"))throw new IllegalArgumentException("This content type is not allowed.");Files.createDirectories(root);String stored=UUID.randomUUID()+"."+ext;Path target=root.resolve(stored).normalize();if(!target.startsWith(root))throw new IllegalArgumentException("Invalid file name.");file.transferTo(target);return new StoredFile(original,stored,type,file.getSize(),target);}
 /** Saves a photo or logo and returns its stored name. The type comes from the content, never from the name sent along. */
 public String savePicture(MultipartFile file)throws IOException{
  if(file==null||file.isEmpty())throw new IllegalArgumentException("Choose a picture first.");if(file.getSize()>2L*1024*1024)throw new IllegalArgumentException("Pictures must be 2 MB or smaller.");
  byte[] b=file.getBytes();String type=pictureType(b);if(type==null)throw new IllegalArgumentException("Choose a PNG, JPG or WebP picture.");
  Files.createDirectories(root);String stored=UUID.randomUUID()+"."+type;Files.write(root.resolve(stored),b);return stored;
 }
 private static String pictureType(byte[] b){
  if(b.length<12)return null;String head=new String(b,0,12,java.nio.charset.StandardCharsets.ISO_8859_1);
  return head.startsWith("\u0089PNG\r\n")?"png":head.startsWith("\u00ff\u00d8\u00ff")?"jpg":head.startsWith("RIFF")&&head.endsWith("WEBP")?"webp":null;
 }
 public void delete(String stored){if(stored!=null)try{Files.deleteIfExists(resolve(stored));}catch(IOException ignored){}}
 public Path resolve(String stored){Path path=root.resolve(stored).normalize();if(!path.startsWith(root))throw new IllegalArgumentException("Invalid file reference.");return path;}
 public record StoredFile(String originalName,String storedName,String contentType,long size,Path path){}
}
