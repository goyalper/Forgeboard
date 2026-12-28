package in.forgesoft.forgeboard.api;

import in.forgesoft.forgeboard.domain.AppUser;
import in.forgesoft.forgeboard.domain.Workspace;
import in.forgesoft.forgeboard.repo.AppUserRepository;
import in.forgesoft.forgeboard.repo.WorkspaceMemberRepository;
import in.forgesoft.forgeboard.repo.WorkspaceRepository;
import in.forgesoft.forgeboard.service.CompanyCodes;
import in.forgesoft.forgeboard.service.PrivateFileStorage;
import in.forgesoft.forgeboard.service.WorkspaceService;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.time.Duration;
import java.util.Map;

/** Profile photos, seen by colleagues, and company logos, which the company's sign-in page shows to anyone. */
@RestController
public class PictureController {
    private final WorkspaceService current;
    private final AppUserRepository users;
    private final WorkspaceRepository workspaces;
    private final WorkspaceMemberRepository members;
    private final CompanyCodes codes;
    private final PrivateFileStorage storage;

    public PictureController(WorkspaceService current, AppUserRepository users, WorkspaceRepository workspaces,
                             WorkspaceMemberRepository members, CompanyCodes codes, PrivateFileStorage storage) {
        this.current = current;
        this.users = users;
        this.workspaces = workspaces;
        this.members = members;
        this.codes = codes;
        this.storage = storage;
    }

    @PostMapping("/api/me/photo")
    public Map<String, String> setPhoto(@RequestParam("file") MultipartFile file) throws IOException {
        AppUser user = current.currentUser();
        String old = user.getPhotoFile();
        user.setPhotoFile(storage.savePicture(file));
        users.save(user);
        storage.delete(old);
        return Map.of("photo", user.getPhotoUrl());
    }

    @DeleteMapping("/api/me/photo")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void removePhoto() {
        AppUser user = current.currentUser();
        String old = user.getPhotoFile();
        user.setPhotoFile(null);
        users.save(user);
        storage.delete(old);
    }

    @GetMapping("/api/photos/{userId}")
    public ResponseEntity<Resource> photo(@PathVariable Long userId) {
        if (!members.existsByWorkspaceIdAndUserId(current.currentMembership().getWorkspaceId(), userId)) throw notFound();
        return picture(users.findById(userId).map(AppUser::getPhotoFile).orElse(null), CacheControl.maxAge(Duration.ofDays(1)).cachePrivate());
    }

    @PostMapping("/api/company/logo")
    public Map<String, String> setLogo(@RequestParam("file") MultipartFile file) throws IOException {
        current.requireWritable();
        current.requireAdmin();
        Workspace company = current.currentWorkspace();
        String old = company.getLogoFile();
        company.setLogoFile(storage.savePicture(file));
        workspaces.save(company);
        storage.delete(old);
        return Map.of("logo", company.getLogoUrl());
    }

    @DeleteMapping("/api/company/logo")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void removeLogo() {
        current.requireWritable();
        current.requireAdmin();
        Workspace company = current.currentWorkspace();
        String old = company.getLogoFile();
        company.setLogoFile(null);
        workspaces.save(company);
        storage.delete(old);
    }

    @GetMapping("/logo/{code}")
    public ResponseEntity<Resource> logo(@PathVariable String code) {
        return picture(codes.find(CompanyCodes.normalize(code)).map(Workspace::getLogoFile).orElse(null), CacheControl.maxAge(Duration.ofDays(1)).cachePublic());
    }

    private ResponseEntity<Resource> picture(String stored, CacheControl cache) {
        if (stored == null) throw notFound();
        Resource file = new FileSystemResource(storage.resolve(stored));
        if (!file.exists()) throw notFound();
        String type = stored.substring(stored.lastIndexOf('.') + 1);
        return ResponseEntity.ok().contentType(MediaType.parseMediaType("image/" + ("jpg".equals(type) ? "jpeg" : type))).cacheControl(cache).body(file);
    }

    private static ResponseStatusException notFound() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, "Picture not found.");
    }
}
