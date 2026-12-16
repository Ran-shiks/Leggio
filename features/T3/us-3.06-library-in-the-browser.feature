@T3 @US-3.06
Feature: US-3.06 The library in the browser
  As the admin
  I want to see my whole library on the PC
  So that I can choose what to read on a big screen

  Background:
    Given the server is running
    And a browser is connected as the admin
    And the library contains "Dracula", "Emma" and "Frankenstein"

  @web @approved
  Scenario: The browser shows the same library as the phone
    When I open the library in the browser
    Then I see "Dracula", "Emma" and "Frankenstein" with cover, title, author and progress

  @web @approved
  Scenario: Search, sort, filters and shelves work as on the phone
    Given the shelf "Novels" contains "Dracula" and "Emma"
    When I select the shelf "Novels" and search for "emma"
    Then the results are "Emma"

  @web @approved
  Scenario: The library updates when the phone changes it
    Given the library is open in the browser
    When I import "middlemarch.epub" on the phone
    Then "Middlemarch" appears in the browser within 2 seconds

  @server @approved
  Scenario: Covers are served as images
    When the browser asks for the cover of "Dracula"
    Then it receives a JPEG image
