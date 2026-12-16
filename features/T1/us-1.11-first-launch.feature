@T1 @US-1.11
Feature: US-1.11 First launch prepares Leggio
  As the admin
  I want Leggio to be ready the first time I open it
  So that I can import a book straight away

  @domain @approved
  Scenario: The admin profile and the phone device exist from the start
    Given Leggio has never been opened
    When Leggio starts
    Then there is a profile "owner" with role "owner"
    And there is a device "local" that belongs to the profile "owner"
    And there are no other profiles or devices

  @domain @approved
  Scenario: Default settings are created
    Given Leggio has never been opened
    When Leggio starts
    Then these settings have these values:
      | key                     | value |
      | server.port             | 8080  |
      | server.idle_timeout_min | 30    |
      | server.max_clients      | 5     |
      | server.max_upload_mb    | 300   |
      | backup.reminder_days    | 30    |

  @domain @approved
  Scenario: The five highlight colours have default names
    Given Leggio has never been opened
    When Leggio starts
    Then the profile "owner" has a name for each of the colours 1 to 5
