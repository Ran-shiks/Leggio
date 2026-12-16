@T5 @US-5.04
Feature: US-5.04 Back up and restore everything
  As the admin
  I want one file that contains my whole Leggio
  So that I lose nothing if I uninstall the app or change phone

  @domain @approved
  Scenario: The backup contains everything
    Given the library has 3 books, 2 shelves, 1 guest and annotations
    When I create a backup
    Then I get one .zip file named like "leggio-backup-2026-12-14.zip"
    And it contains the book files, covers, positions, annotations, colour names, shelves, profiles, devices and settings

  @domain @approved
  Scenario: Restore on another phone
    Given a backup made on the old phone
    When I restore it on a new phone with an empty Leggio
    Then the library, shelves, annotations and positions are the same as on the old phone
    And approved browsers must enter with the code but need no new approval

  @ui @approved
  Scenario: Restoring replaces the current data after a warning
    Given the library is not empty
    When I choose a backup to restore
    Then I see "Everything currently in Leggio will be replaced. Continue?"
    And nothing changes if I tap "Cancel"

  @domain @approved
  Scenario: A file that is not a Leggio backup is refused
    When I restore "holiday-photos.zip"
    Then I see the message "This file is not a Leggio backup"
    And nothing changes

  @web @approved
  Scenario: Back up and restore from the browser
    Given a browser is connected as the admin
    When I click "Download backup"
    Then the browser saves a Leggio backup .zip
    When I upload that backup in "Restore" and confirm
    Then the data is restored and the server restarts

  @domain @approved
  Scenario Outline: Backup reminder
    Given the backup reminder is set to 30 days
    And the last backup was <days> days ago
    When I open Leggio
    Then <result>

    Examples:
      | days | result                                                 |
      | 29   | no reminder is shown                                   |
      | 31   | I see "Your last backup was 31 days ago. Back up now?" |

  @domain @approved
  Scenario: The reminder can be turned off
    Given the backup reminder is off
    And the last backup was 90 days ago
    When I open Leggio
    Then no reminder is shown
