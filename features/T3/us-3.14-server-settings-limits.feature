@T3 @US-3.14
Feature: US-3.14 Server settings accept only sensible values
  As the admin
  I want the settings to refuse values that would break the server
  So that I cannot lock myself out by mistake

  @domain @approved
  Scenario Outline: Values outside the allowed range are refused
    When I set "<setting>" to <value>
    Then I see the error "<error>"
    And the setting keeps its previous value

    Examples:
      | setting                 | value | error                     |
      | server.port             | 80    | Between 1024 and 65535    |
      | server.idle_timeout_min | 2     | Between 5 and 240 minutes |
      | server.max_clients      | 0     | Between 1 and 20 devices  |
      | server.max_upload_mb    | 5000  | Between 10 and 2000 MB    |
      | backup.reminder_days    | 400   | Between 1 and 365 days    |

  @ui @approved
  Scenario: Unsaved changes are not lost by accident
    Given I changed the port to 8090 without saving
    When I press Back
    Then I see "Discard changes?" with "Discard" and "Keep editing"
