package tn.pi.selenium;

import org.junit.jupiter.api.*;
import org.openqa.selenium.*;
import org.openqa.selenium.chrome.ChromeDriver;

import static org.junit.jupiter.api.Assertions.*;

public class LoginTest {

    private WebDriver driver;
    private String baseUrl = "http://localhost:8082";

    @BeforeEach
    public void setUp() {
        driver = new ChromeDriver();
        driver.manage().window().maximize();
    }

    @AfterEach
    public void tearDown() {
        if (driver != null) {
            driver.quit();
        }
    }

    // ==========================
    // CASE 1: ĐĂNG NHẬP THÀNH CÔNG
    // ==========================
    @Test
    public void testLoginSuccess() {
        driver.get(baseUrl + "/login");

        driver.findElement(By.name("email")).sendKeys("quang.bs@clinic.com");
        driver.findElement(By.name("password")).sendKeys("password123");

        driver.findElement(By.xpath("//button[@type='submit']")).click();

        // Chờ redirect
        sleep(1500);

        String currentUrl = driver.getCurrentUrl();
        assertTrue(currentUrl.contains("/doctor/dashboard"),
                "Đăng nhập thất bại — không chuyển tới dashboard!");
    }

    // ==========================
    // CASE 2: ĐĂNG NHẬP THẤT BẠI
    // ==========================
    @Test
    public void testLoginFail() {
        driver.get(baseUrl + "/login");

        driver.findElement(By.name("email")).sendKeys("wrong@gmail.com");
        driver.findElement(By.name("password")).sendKeys("wrongpass");

        driver.findElement(By.xpath("//button[@type='submit']")).click();

        sleep(1500);

        WebElement alert = driver.findElement(By.className("alert-danger"));

        assertTrue(alert.isDisplayed(), "Không hiển thị thông báo lỗi!");

        String msg = alert.getText();
        assertTrue(msg.contains("Invalid"), "Thông báo lỗi không đúng!");
    }

    // Hàm delay
    private void sleep(long ms) {
        try { Thread.sleep(ms); } catch (Exception ignored) {}
    }
}
