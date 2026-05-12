package tn.pi.controllers;

import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.Resource;
import org.springframework.core.io.UrlResource;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.MediaTypeFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseBody;
import org.springframework.web.bind.annotation.SessionAttribute;
import org.springframework.web.multipart.MultipartFile;
import tn.pi.Services.UserService;
import tn.pi.entities.User;

import java.io.IOException;
import java.io.InputStream;
import java.net.MalformedURLException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.TimeUnit;

@Controller
@RequestMapping("/profile")
public class PatientController {

    private static final Logger logger = LoggerFactory.getLogger(PatientController.class);
    private static final Path PATIENT_UPLOAD_DIR = Paths.get("uploads", "patients");
    private static final long MAX_IMAGE_SIZE_BYTES = 3L * 1024 * 1024;
    private static final Set<String> ALLOWED_IMAGE_CONTENT_TYPES = Set.of(
            "image/jpeg", "image/png", "image/webp"
    );
    private static final Set<String> ALLOWED_IMAGE_EXTENSIONS = Set.of(".jpg", ".jpeg", ".png", ".webp");

    private final UserService userService;

    public PatientController(UserService userService) {
        this.userService = userService;
    }

    @GetMapping
    public String showProfile(Model model,
                              @ModelAttribute("msg") String flashMessage,
                              @ModelAttribute("errorMsg") String flashError,
                              @SessionAttribute(value = "loggedInUser", required = false) User loggedInUser,
                              HttpSession session) {
        if (loggedInUser == null) {
            return "redirect:/login";
        }

        String sessionMsg = (String) session.getAttribute("msg");
        if (sessionMsg != null && !sessionMsg.isBlank()) {
            model.addAttribute("msg", sessionMsg);
            session.removeAttribute("msg");
        }

        if (flashMessage != null && !flashMessage.isBlank()) {
            model.addAttribute("msg", flashMessage);
        }
        if (flashError != null && !flashError.isBlank()) {
            model.addAttribute("errorMsg", flashError);
        }
        model.addAttribute("user", loggedInUser);
        return "profile";
    }

    @GetMapping("/edit")
    public String editProfile(Model model,
                              @ModelAttribute("errorMsg") String flashError,
                              @SessionAttribute(value = "loggedInUser", required = false) User loggedInUser) {
        if (loggedInUser == null) {
            return "redirect:/login";
        }
        if (flashError != null && !flashError.isBlank()) {
            model.addAttribute("errorMsg", flashError);
        }
        model.addAttribute("user", loggedInUser);
        return "edit-profile";
    }

    @PostMapping("/update")
    public String updateProfile(@Valid @ModelAttribute("user") User updatedUser,
                                BindingResult result,
                                @RequestParam(value = "profileImage", required = false) MultipartFile profileImage,
                                HttpSession session,
                                Model model) {
        User loggedInUser = (User) session.getAttribute("loggedInUser");

        if (loggedInUser == null) {
            return "redirect:/login";
        }

        if (result.hasErrors()) {
            logger.info("Validation errors: {}", result.getAllErrors());
            model.addAttribute("errorMsg", "Dữ liệu chưa hợp lệ, vui lòng kiểm tra lại.");
            return "edit-profile";
        }

        Optional<User> existingUserWithEmail = userService.findByEmail(updatedUser.getEmail());
        if (existingUserWithEmail.isPresent()
                && !existingUserWithEmail.get().getId().equals(loggedInUser.getId())) {
            model.addAttribute("errorMsg", "Email đã được sử dụng bởi tài khoản khác.");
            model.addAttribute("user", updatedUser);
            return "edit-profile";
        }

        logger.info("Updating profile for user: {}", loggedInUser.getEmail());

        Optional<User> userFromDb = userService.findById(loggedInUser.getId());

        if (userFromDb.isPresent()) {
            User user = userFromDb.get();
            user.setFullName(updatedUser.getFullName());
            user.setEmail(updatedUser.getEmail());
            user.setAge(updatedUser.getAge());
            user.setPhone(updatedUser.getPhone());
            user.setAddress(updatedUser.getAddress());
            user.setGender(updatedUser.getGender());
            user.setDob(updatedUser.getDob());

            if (updatedUser.getPassword() != null && !updatedUser.getPassword().isBlank()) {
                user.setPassword(updatedUser.getPassword());
            }

            String uploadError = saveUserPhoto(user, profileImage);
            if (uploadError != null) {
                model.addAttribute("errorMsg", uploadError);
                model.addAttribute("user", user);
                return "edit-profile";
            }

            userService.save(user);
            session.setAttribute("loggedInUser", user);
            session.setAttribute("msg", "Cập nhật hồ sơ thành công.");
            logger.info("Session updated successfully.");
        } else {
            logger.warn("User not found in the database!");
            return "redirect:/profile?error=user_not_found";
        }

        return "redirect:/profile";
    }

    @PostMapping("/delete")
    public String deleteProfile(HttpSession session) {
        User loggedInUser = (User) session.getAttribute("loggedInUser");

        if (loggedInUser == null) {
            return "redirect:/login";
        }

        logger.info("Deleting profile for user: {}", loggedInUser.getEmail());
        userService.deleteByEmail(loggedInUser.getEmail());
        session.invalidate();

        return "redirect:/login";
    }

    @GetMapping("/photo/{filename:.+}")
    @ResponseBody
    public ResponseEntity<Resource> getPatientPhoto(@PathVariable String filename) {
        if (filename == null || filename.isBlank() || filename.contains("..") || filename.contains("/") || filename.contains("\\")) {
            return ResponseEntity.badRequest().build();
        }

        try {
            Path uploadRoot = PATIENT_UPLOAD_DIR.toAbsolutePath().normalize();
            Path filePath = uploadRoot.resolve(filename).normalize();
            if (!filePath.startsWith(uploadRoot) || !Files.exists(filePath) || !Files.isRegularFile(filePath)) {
                return ResponseEntity.notFound().build();
            }

            Resource resource = new UrlResource(filePath.toUri());
            MediaType mediaType = MediaTypeFactory.getMediaType(resource).orElse(MediaType.APPLICATION_OCTET_STREAM);
            return ResponseEntity.ok()
                    .cacheControl(CacheControl.maxAge(1, TimeUnit.DAYS))
                    .contentType(mediaType)
                    .body(resource);
        } catch (MalformedURLException e) {
            return ResponseEntity.notFound().build();
        }
    }

    private String saveUserPhoto(User user, MultipartFile profileImage) {
        if (user == null || profileImage == null || profileImage.isEmpty()) {
            return null;
        }

        if (profileImage.getSize() > MAX_IMAGE_SIZE_BYTES) {
            return "Ảnh vượt quá dung lượng cho phép (tối đa 3MB).";
        }

        String contentType = profileImage.getContentType();
        if (contentType == null
                || !ALLOWED_IMAGE_CONTENT_TYPES.contains(contentType.toLowerCase(Locale.ROOT))) {
            return "Chỉ chấp nhận ảnh JPG, PNG hoặc WEBP.";
        }

        String extension = resolveExtension(profileImage.getOriginalFilename(), contentType);
        if (extension == null) {
            return "Định dạng tệp ảnh không hợp lệ.";
        }

        try {
            Files.createDirectories(PATIENT_UPLOAD_DIR);

            String fileName = "patient-" + user.getId() + "-" + System.currentTimeMillis() + extension;
            Path targetPath = PATIENT_UPLOAD_DIR.resolve(fileName).normalize();

            try (InputStream inputStream = profileImage.getInputStream()) {
                Files.copy(inputStream, targetPath, StandardCopyOption.REPLACE_EXISTING);
            }

            deleteUserPhotoIfExists(user.getPhotoFilename());
            user.setPhotoFilename(fileName);
            return null;
        } catch (IOException ex) {
            return "Không thể lưu ảnh lúc này. Vui lòng thử lại.";
        }
    }

    private void deleteUserPhotoIfExists(String oldFilename) {
        if (oldFilename == null || oldFilename.isBlank()) {
            return;
        }
        if (oldFilename.contains("..") || oldFilename.contains("/") || oldFilename.contains("\\")) {
            return;
        }
        try {
            Path oldFile = PATIENT_UPLOAD_DIR.resolve(oldFilename).normalize();
            Files.deleteIfExists(oldFile);
        } catch (IOException ignored) {
        }
    }

    private String resolveExtension(String originalFileName, String contentType) {
        if (originalFileName != null && !originalFileName.isBlank()) {
            String lowerName = originalFileName.trim().toLowerCase(Locale.ROOT);
            for (String extension : ALLOWED_IMAGE_EXTENSIONS) {
                if (lowerName.endsWith(extension)) {
                    return extension;
                }
            }
        }

        if (contentType == null) {
            return null;
        }

        return switch (contentType.toLowerCase(Locale.ROOT)) {
            case "image/jpeg" -> ".jpg";
            case "image/png" -> ".png";
            case "image/webp" -> ".webp";
            default -> null;
        };
    }
}
