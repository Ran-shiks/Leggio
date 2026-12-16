@T5 @US-5.06
Feature: US-5.06 Italian and English interface
  As a user
  I want Leggio in my language
  So that every screen is easy to understand

  @ui @approved
  Scenario Outline: The app follows the phone's language
    Given the phone language is <language>
    When I open Leggio
    Then the library button reads "<import>"

    Examples:
      | language | import   |
      | Italian  | Importa  |
      | English  | Import   |
      | German   | Import   |

  @web @approved
  Scenario Outline: The browser follows the browser's language
    Given the browser language is <language>
    When I open the entry page
    Then the code field is labelled "<label>"

    Examples:
      | language | label             |
      | Italian  | Codice di accesso |
      | English  | Access code       |

  @domain @approved
  Scenario: Every text has both languages
    When the translation check runs
    Then every text of the app and of the web pages exists in Italian and in English
