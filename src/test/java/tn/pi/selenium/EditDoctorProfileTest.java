package tn.pi.selenium;

import io.github.bonigarcia.wdm.WebDriverManager;
import org.junit.jupiter.api.*;
import org.openqa.selenium.*;
import org.openqa.selenium.chrome.ChromeDriver;

import static org.junit.jupiter.api.Assertions.*;

public class EditDoctorProfileTest {

    private WebDriver driver;
    private final String BASE_URL = "http://localhost:8082";

    @BeforeEach
    void setUp() {
        WebDriverManager.chromedriver().setup();
        driver = new ChromeDriver();
        driver.manage().window().maximize();
    }

    @AfterEach
    void tearDown() {
        if (driver != null) {
            driver.quit();
        }
    }

    @Test
    void testEditDoctorProfile() throws InterruptedException {

        // 1️⃣ Điều hướng đến trang login
        driver.get(BASE_URL + "/doctor/login");

        // 2️⃣ Nhập email và password
        driver.findElement(By.name("email")).sendKeys("quang.bs@clinic.com");
        driver.findElement(By.name("password")).sendKeys("password123");

        // 3️⃣ Submit login form
        driver.findElement(By.cssSelector("button[type='submit']")).click();

        Thread.sleep(1500);

        // 4️⃣ Điều hướng đến trang edit profile
        driver.get(BASE_URL + "/doctor/profile/edit");

        Thread.sleep(1500);

        // 5️⃣ Nhập thông tin mới
        WebElement username = driver.findElement(By.name("username"));
        username.clear();
        username.sendKeys("BacSiNewName");

        WebElement email = driver.findElement(By.name("email"));
        email.clear();
        email.sendKeys("newsdoctor@example.com");

        WebElement specialization = driver.findElement(By.name("specialization"));
        specialization.clear();
        specialization.sendKeys("Tim mạch");

        WebElement password = driver.findElement(By.id("password"));
        password.clear();
        password.sendKeys("98765");

        // 6️⃣ Submit form
        driver.findElement(By.cssSelector("button[type='submit']")).click();

        Thread.sleep(1500);

        // 7️⃣ Kiểm tra redirect về trang profile
        String currentUrl = driver.getCurrentUrl();
        assertTrue(currentUrl.contains("/doctor/profile"),
                "Không redirect về /doctor/profile. URL hiện tại: " + currentUrl);
    }
}
