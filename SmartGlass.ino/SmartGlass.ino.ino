/*
  Smart Glass – ESP32-S3 + MPU6050 (gyro-only heading) + BLE NUS RX + OLED (SSD1306 I2C)

  OLED behavior:
    1) Not connected  -> "Connect app"
    2) On connect     -> "Connected" for 1s (then clears)
    3) After BRG gets -> show guidance: "STRAIGHT", "SLIGHT LEFT/RIGHT", "TURN LEFT/RIGHT"
    4) Incoming call  -> show "Incoming Call..." on a new line while phone rings (auto-hides)

  Serial prints (115200) still include:
    Facing, Phone B, Move Δ, Guidance (+ IMU info)

  BLE RX (from phone app):
    "BRG:<deg>"                      -> updates bearingDeg
    "CALL:INCOMING|<name>|<phone>"   -> shows "Incoming Call..." (OLED + Serial)

  Hotkeys:
    a  -> auto-align yaw offset using current B
    [  -> yawOffsetDeg -= 1°      ]  -> +1°
    ;  -> yawOffsetDeg -= 5°      '  -> +5°
    z  -> yawOffsetDeg = 0°
    r  -> set headingZero = current shown heading
    d  -> print sensitivity thresholds
*/

#include <Wire.h>
#include <math.h>
#include <Adafruit_MPU6050.h>
#include <Adafruit_Sensor.h>

// ---- OLED ----
#include <Adafruit_GFX.h>
#include <Adafruit_SSD1306.h>
#define SCREEN_WIDTH 128
#define SCREEN_HEIGHT 64
// Change 0x3C to 0x3D if your module uses that address
#define OLED_ADDR 0x3C
Adafruit_SSD1306 display(SCREEN_WIDTH, SCREEN_HEIGHT, &Wire, -1);

// ---- I2C pins ----
#define SDA_PIN 8
#define SCL_PIN 9

Adafruit_MPU6050 mpu;

// Gyro integration
float gyroBiasX    = 0.0f;   // rad/s bias
float headingDeg   = 0.0f;   // raw integrated heading (0..360)
float headingZero  = 0.0f;   // for display only
float yawOffsetDeg = 0.0f;   // calibration offset applied to raw heading
const bool FLIP_EAST_WEST = true;

unsigned long lastMicros = 0;

// Bearing B from phone (deg, 0..360), NAN until received
float bearingDeg = NAN;
bool  hasBearing = false;

// ---- Sensitivity thresholds (degrees) ----
float DEAD_ZONE   = 25.0f;   // ≤ this → STRAIGHT (less sensitive => larger number)
float SLIGHT_ZONE = 60.0f;   // (DEAD_ZONE, SLIGHT_ZONE] → SLIGHT L/R, above → TURN L/R

// ---- BLE (Nordic UART Service) ----
#include <BLEDevice.h>
#include <BLEServer.h>
#include <BLEUtils.h>
#include <BLE2902.h>

static BLEUUID NUS_SERVICE("6E400001-B5A3-F393-E0A9-E50E24DCCA9E");
static BLEUUID NUS_RX     ("6E400002-B5A3-F393-E0A9-E50E24DCCA9E"); // phone writes here

BLEServer* pServer = nullptr;
BLECharacteristic* pRxChar = nullptr;

// ---- Connection + OLED state ----
volatile bool appConnected = false;
unsigned long connectedFlashUntil = 0;           // show "Connected" until this time

// Incoming call display control (hide if no tick for CALL_TIMEOUT)
bool showCall = false;
unsigned long lastCallTick = 0;
const uint32_t CALL_TIMEOUT = 2500;              // ms

// ---------- helpers ----------
static float wrap360(float deg) {
  while (deg >= 360.0f) deg -= 360.0f;
  while (deg < 0.0f)    deg += 360.0f;
  return deg;
}
static float wrap180(float deg) {
  // result in (-180, 180]
  deg = fmodf(deg + 180.0f, 360.0f);
  if (deg < 0) deg += 360.0f;
  return deg - 180.0f;
}

void calibrateGyroX(uint16_t ms = 2000) {
  Serial.printf("Calibrating gyro X for ~%u ms. Keep still...\n", ms);
  uint32_t start = millis(); uint32_t count = 0; double acc = 0.0;
  sensors_event_t a, g, t;
  while (millis() - start < ms) {
    mpu.getEvent(&a, &g, &t);
    acc += g.gyro.x; count++; delay(2);
  }
  gyroBiasX = (float)(acc / (double)count);
  Serial.print("Gyro X bias: "); Serial.print(gyroBiasX, 6); Serial.println(" rad/s");
}

// ---------- guidance (avoid custom types that confuse Arduino preproc) ----------
enum { G_STRAIGHT = 0, G_SLIGHT_LEFT, G_SLIGHT_RIGHT, G_TURN_LEFT, G_TURN_RIGHT };

int guidanceFromDelta(float delta) {
  float a = fabs(delta);
  if (a <= DEAD_ZONE)   return G_STRAIGHT;
  if (a <= SLIGHT_ZONE) return (delta > 0) ? G_SLIGHT_RIGHT : G_SLIGHT_LEFT;
  return (delta > 0) ? G_TURN_RIGHT : G_TURN_LEFT;
}
const char* guidanceToText(int code) {
  switch (code) {
    case G_STRAIGHT:     return "STRAIGHT";
    case G_SLIGHT_LEFT:  return "SLIGHT LEFT";
    case G_SLIGHT_RIGHT: return "SLIGHT RIGHT";
    case G_TURN_LEFT:    return "TURN LEFT";
    case G_TURN_RIGHT:   return "TURN RIGHT";
    default:             return "?";
  }
}
void printThresholds() {
  Serial.print("Sensitivity: DEAD_ZONE="); Serial.print(DEAD_ZONE,1);
  Serial.print("°, SLIGHT_ZONE="); Serial.print(SLIGHT_ZONE,1); Serial.println("°");
}
void printOffsets() {
  Serial.print("yawOffsetDeg="); Serial.print(yawOffsetDeg,1);
  Serial.print("°, headingZero="); Serial.print(headingZero,1);
  Serial.println("°");
}

// ---------- BLE callbacks ----------
class MyServerCallbacks : public BLEServerCallbacks {
  void onConnect(BLEServer* p) override {
    appConnected = true;
    connectedFlashUntil = millis() + 1000; // show "Connected" for 1s
  }
  void onDisconnect(BLEServer* p) override {
    appConnected = false;
    hasBearing = false;
    BLEDevice::startAdvertising();
  }
};

class RxCallback : public BLECharacteristicCallbacks {
  void onWrite(BLECharacteristic* c) override {
    String val = c->getValue();
    if (!val.length()) return;
    val.trim();

    if (val.startsWith("BRG:")) {
      // Android sends "BRG:123.4"
      String num = val.substring(4);
      num.trim();
      if (num.length() > 0) {
        float b = num.toFloat();
        bearingDeg = wrap360(b);
        hasBearing = true;
        Serial.print("Phone B: "); Serial.print(bearingDeg, 1); Serial.println("°");
      }
    } else if (val.startsWith("CALL:INCOMING|")) {
      // Only show a simple notice (as requested)
      Serial.println("Incoming Call...");
      showCall = true;
      lastCallTick = millis();
    } else {
      // Other / debug
      // Serial.print("RX: "); Serial.println(val);
    }
  }
};

// ---------- OLED rendering ----------
void drawCentered(const char* text, int y, uint8_t size) {
  display.setTextSize(size);
  display.setTextColor(SSD1306_WHITE);
  int16_t x1, y1;
  uint16_t w, h;
  display.getTextBounds(text, 0, 0, &x1, &y1, &w, &h);
  int x = (SCREEN_WIDTH - w) / 2;
  if (x < 0) x = 0;
  display.setCursor(x, y);
  display.print(text);
}

void updateOLED(const char* guidanceText) {
  display.clearDisplay();

  if (!appConnected) {
    drawCentered("Connect app", 24, 2);            // big text centered
  } else if (millis() < connectedFlashUntil) {
    drawCentered("Connected", 24, 2);
  } else if (hasBearing) {
    // Show guidance big in the middle
    drawCentered(guidanceText, 18, 2);
  } else {
    drawCentered("Waiting bearing...", 24, 1);
  }

  // Call status on a new line (bottom area)
  if (showCall && (millis() - lastCallTick) <= CALL_TIMEOUT) {
    display.setTextSize(1);
    display.setTextColor(SSD1306_WHITE);
    display.setCursor(0, 56);
    display.print("Incoming Call...");
  } else {
    showCall = false; // timeout expired
  }

  display.display();
}

// ---------- setup ----------
void setup() {
  Serial.begin(115200);
  delay(400);

  Wire.begin(SDA_PIN, SCL_PIN, 400000);

  // OLED
  if (!display.begin(SSD1306_SWITCHCAPVCC, OLED_ADDR)) {
    Serial.println("SSD1306 init failed. Check wiring/address.");
    while (1) delay(10);
  }
  display.clearDisplay();
  drawCentered("Smart Glass", 24, 2);
  display.display();
  delay(700);
  display.clearDisplay(); display.display();

  // IMU
  if (!mpu.begin(0x68, &Wire)) {
    Serial.println("MPU6050 not found at 0x68, trying 0x69...");
    if (!mpu.begin(0x69, &Wire)) {
      Serial.println("Failed to find MPU6050. Check wiring/power.");
      while (1) delay(10);
    }
  }
  Serial.println("MPU6050 found.");
  mpu.setAccelerometerRange(MPU6050_RANGE_4_G);
  mpu.setGyroRange(MPU6050_RANGE_500_DEG);
  mpu.setFilterBandwidth(MPU6050_BAND_21_HZ);
  calibrateGyroX(2000);
  lastMicros = micros();

  // BLE
  BLEDevice::init("Smart Glass"); // <— advertise as Smart Glass
  pServer = BLEDevice::createServer();
  pServer->setCallbacks(new MyServerCallbacks());

  BLEService* svc = pServer->createService(NUS_SERVICE);
  pRxChar = svc->createCharacteristic(
    NUS_RX, BLECharacteristic::PROPERTY_WRITE | BLECharacteristic::PROPERTY_WRITE_NR);
  pRxChar->setCallbacks(new RxCallback());

  svc->start();
  BLEAdvertising* adv = BLEDevice::getAdvertising();
  adv->addServiceUUID(NUS_SERVICE);
  adv->setScanResponse(true);
  BLEDevice::startAdvertising();

  Serial.println("Advertising BLE NUS as \"Smart Glass\".");
  Serial.println("Keys: a=auto-align, [ / ] = -1° / +1°, ; / ' = -5° / +5°, z=reset offset, r=zero display heading, d=print sensitivity");
  printOffsets();
  printThresholds();
}

// ---------- loop ----------
void loop() {
  // Serial hotkeys
  if (Serial.available()) {
    char c = Serial.read();
    if (c == 'r' || c == 'R') {
      headingZero = wrap360(headingDeg + yawOffsetDeg);
      Serial.print("Heading zeroed (display). New North at ");
      Serial.print(headingZero, 1); Serial.println("°");
    } else if (c == 'z' || c == 'Z') {
      yawOffsetDeg = 0.0f; Serial.println("Yaw offset reset to 0°."); printOffsets();
    } else if (c == 'a' || c == 'A') {
      if (!isnan(bearingDeg)) {
        yawOffsetDeg = wrap180(bearingDeg - headingDeg);
        Serial.print("Auto-aligned. New yawOffsetDeg = ");
        Serial.print(yawOffsetDeg,1); Serial.println("°");
        printOffsets();
      } else {
        Serial.println("Auto-align failed: no phone bearing (B) yet.");
      }
    } else if (c == '[') {
      yawOffsetDeg = wrap180(yawOffsetDeg - 1.0f);  Serial.println("Yaw offset -1°");  printOffsets();
    } else if (c == ']') {
      yawOffsetDeg = wrap180(yawOffsetDeg + 1.0f);  Serial.println("Yaw offset +1°");  printOffsets();
    } else if (c == ';') {
      yawOffsetDeg = wrap180(yawOffsetDeg - 5.0f);  Serial.println("Yaw offset -5°");  printOffsets();
    } else if (c == '\'') {
      yawOffsetDeg = wrap180(yawOffsetDeg + 5.0f);  Serial.println("Yaw offset +5°");  printOffsets();
    } else if (c == 'd' || c == 'D') {
      printThresholds();
    }
  }

  // Time step
  unsigned long now = micros();
  float dt = (now - lastMicros) / 1e6f; if (dt <= 0) dt = 1e-3f;
  lastMicros = now;

  // IMU read
  sensors_event_t accelEvent, gyroEvent, tempEvent;
  mpu.getEvent(&accelEvent, &gyroEvent, &tempEvent);

  // Integrate gyro X as yaw due to mounting
  float yawRate = gyroEvent.gyro.x - gyroBiasX;  // rad/s
  if (FLIP_EAST_WEST) yawRate = -yawRate;

  headingDeg += yawRate * dt * 180.0f / PI;
  headingDeg = wrap360(headingDeg);

  // Compensated heading for comparison: H_comp = H_raw + yawOffsetDeg
  float headingComp  = wrap360(headingDeg + yawOffsetDeg);

  // Display heading with your zero (cosmetic)
  float headingShown = wrap360(headingComp - headingZero);

  // Compute delta & guidance
  bool haveB = !isnan(bearingDeg);
  float delta = NAN;                 // signed shortest difference in (-180, 180]
  int guideCode = G_STRAIGHT;
  if (haveB) {
    delta = wrap180(bearingDeg - headingComp);
    guideCode = guidanceFromDelta(delta);
  }

  // Serial line (detailed)
  Serial.print("Facing: "); Serial.print(headingShown, 1); Serial.print("°");
  Serial.print(" | Phone B: "); if (haveB) Serial.print(bearingDeg, 1); else Serial.print("--"); Serial.print("°");
  Serial.print(" | Move Δ: "); if (haveB) Serial.print(delta, 1); else Serial.print("--");
  Serial.print(" | "); Serial.print(guidanceToText(guideCode));
  Serial.print(" | GyroX(rad/s): "); Serial.print(gyroEvent.gyro.x, 3);
  Serial.print(" | Temp: "); Serial.print(tempEvent.temperature, 1); Serial.println("°C");

  // OLED: guidance text + call banner as specified
  const char* gtxt = guidanceToText(guideCode);
  updateOLED(gtxt);

  delay(100); // ~10 Hz
}
