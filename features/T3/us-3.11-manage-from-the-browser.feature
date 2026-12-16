@T3 @US-3.11
Feature: US-3.11 Manage the library and the server from the browser
  As the admin
  I want to do from the PC everything I do on the phone, except approvals
  So that I can tidy up my library with a keyboard and a big screen

  Background:
    Given the server is running
    And a browser is connected as the admin

  @web @approved
  Scenario: Create, rename and delete shelves
    When I create the shelf "Gothic" in the browser
    And I rename it to "Gothic novels"
    Then the phone shows the shelf "Gothic novels"
    When I delete the shelf "Gothic novels"
    Then the phone shows no shelf "Gothic novels"

  @web @approved
  Scenario: Edit title, author and cover
    Given the library contains a book with title "scan_0042"
    When I change its title to "Il nome della rosa", its author to "Umberto Eco" and upload a new cover
    Then the phone shows "Il nome della rosa" by "Umberto Eco" with the new cover

  @web @approved
  Scenario: Delete a book with the same warning as on the phone
    Given "Dracula" has 34 highlights and 12 notes
    When I choose "Delete" on "Dracula" in the browser
    Then I see "34 highlights and 12 notes will be deleted"
    And I see the buttons "Export annotations first", "Delete" and "Cancel"
    When I choose "Delete"
    Then the phone no longer shows "Dracula"

  @web @approved
  Scenario: Change the server settings
    When I set the idle timeout to 60 minutes and the device limit to 3 in the browser
    Then the phone shows the same settings

  @web @approved
  Scenario: Stop the server from the browser
    When I choose "Stop server" in the browser and confirm
    Then the server stops
    And the browser shows "The server has been stopped"
