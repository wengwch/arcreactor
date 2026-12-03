package cn.veryai.arcreactor.util;

import java.security.SecureRandom;
import java.util.Base64;

public class RandomGenerator {

  private static final SecureRandom SECURE_RANDOM = new SecureRandom();

  private static final int STATE_BYTE_LENGTH = 16;

  public static String generateSecureState() {
    byte[] randomBytes = new byte[STATE_BYTE_LENGTH];
    SECURE_RANDOM.nextBytes(randomBytes);

    return Base64.getUrlEncoder().withoutPadding().encodeToString(randomBytes);
  }

  private static final String STRING_ALLOWED_CHARACTERS =
      "ABCDEFGHIJKLMNOPQRSTUVWXYZ"
          + "abcdefghijklmnopqrstuvwxyz"
          + "0123456789"
          + "_";

  private static final int LENGTH = STRING_ALLOWED_CHARACTERS.length();

  public static String generateRandomStr(int length) {
    if (length <= 0) {
      throw new IllegalArgumentException("长度必须大于 0");
    }

    StringBuilder sb = new StringBuilder(length);
    for (int i = 0; i < length; i++) {
      int randomIndex = SECURE_RANDOM.nextInt(LENGTH);
      sb.append(STRING_ALLOWED_CHARACTERS.charAt(randomIndex));
    }
    return sb.toString();
  }

  private static final String UPPER = "ABCDEFGHIJKLMNOPQRSTUVWXYZ";
  private static final String LOWER = "abcdefghijklmnopqrstuvwxyz";
  private static final String DIGITS = "0123456789";
  private static final int DIGITS_LENGTH = DIGITS.length();

  private static final SecureRandom RANDOM = new SecureRandom();

  public static String generatePassword(int length) {
    if (length < 3) {
      throw new IllegalArgumentException("密码长度不能小于8");
    }

    String allChars = UPPER + LOWER + DIGITS;
    char[] password = new char[length];

    // 保证包含3类字符
    password[0] = randomChar(UPPER);
    password[1] = randomChar(LOWER);
    password[2] = randomChar(DIGITS);

    // 填充剩余字符
    for (int i = 3; i < length; i++) {
      password[i] = randomChar(allChars);
    }

    // 打乱字符顺序
    for (int i = length - 1; i > 0; i--) {
      int j = RANDOM.nextInt(i + 1);
      char temp = password[i];
      password[i] = password[j];
      password[j] = temp;
    }

    return new String(password);
  }

  private static char randomChar(String chars) {
    return chars.charAt(RANDOM.nextInt(chars.length()));
  }

  public static String generateRandomNumericStr(int length) {
    if (length <= 0) {
      throw new IllegalArgumentException("长度必须大于 0");
    }

    StringBuilder sb = new StringBuilder(length);
    for (int i = 0; i < length; i++) {
      int randomIndex = SECURE_RANDOM.nextInt(DIGITS_LENGTH);
      sb.append(DIGITS.charAt(randomIndex));
    }
    return sb.toString();
  }
}
