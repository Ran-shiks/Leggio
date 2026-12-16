@T1 @US-1.12 @manual
Feature: US-1.12 Checklist on a real phone
  As the admin
  I want to try T1 on my own phone
  So that I know it works outside the emulator

  These scenarios are not automated. The admin ticks them off before T1 is done.

  @approved
  Scenario: Install the debug build
    Given a real phone with Android 8.0 or later
    When I install the T1 debug build
    Then Leggio opens on the empty library screen

  @approved
  Scenario: Share a book from other apps
    When I share a PDF to Leggio from the file manager
    And I share an EPUB to Leggio from a browser download or a messaging app
    Then both books appear in the library

  @approved
  Scenario: Open a very large scanned PDF
    When I import and open a scanned PDF of about 300 MB
    Then Leggio does not crash
    And I can turn pages

  @approved
  Scenario: Position survives closing from recent apps
    Given I have read a book for a few minutes
    When I close Leggio from the recent apps list and open it again
    Then the book reopens where I stopped

  @approved
  Scenario: Position survives rotating the screen
    Given I am reading a book
    When I rotate the phone to landscape and back
    Then the reader still shows the same passage
