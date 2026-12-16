@T1 @US-1.10
Feature: US-1.10 Books cannot run code or reach the network
  As the admin
  I want the reader to ignore scripts and remote content inside books
  So that a malicious EPUB cannot harm my phone or my data

  @web @approved
  Scenario: Scripts inside an EPUB are not executed
    Given an EPUB whose chapter contains a script that changes the page title
    When I open the chapter
    Then the page title is unchanged
    And the reader reports a blocked script in its console

  @web @approved
  Scenario: Remote resources inside an EPUB are not loaded
    Given an EPUB whose chapter contains an image from "http://example.com/tracker.png"
    When I open the chapter
    Then the reader makes no request to "example.com"

  @web @approved
  Scenario: EPUBs with obfuscated fonts display their fonts
    Given an EPUB that embeds a font obfuscated with the IDPF algorithm
    When I open the chapter that uses the font
    Then the text is drawn with the embedded font
