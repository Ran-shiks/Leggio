@T1 @US-1.07
Feature: US-1.07 Reading status of each book
  As the admin
  I want each book to be marked "to read", "reading" or "finished"
  So that I can see at a glance what I am reading and what I have finished

  The status belongs to the profile. In T1 the only profile is the admin's.

  @domain @approved
  Scenario: A new book is "to read"
    When I import "dracula.epub"
    Then "Dracula" has status "to read"

  @domain @approved
  Scenario: Opening a book makes it "reading"
    Given "Dracula" has status "to read"
    When I open "Dracula"
    Then "Dracula" has status "reading"

  @domain @approved
  Scenario Outline: A book becomes "finished" from 99% onwards
    Given "Dracula" has status "reading"
    When my reading position reaches <progress>
    Then "Dracula" has status "<status>"

    Examples:
      | progress | status   |
      | 98%      | reading  |
      | 99%      | finished |
      | 100%     | finished |

  @domain @approved
  Scenario: The status can always be changed by hand
    Given "Dracula" has status "reading" at 40%
    When I set the status of "Dracula" to "to read"
    Then "Dracula" has status "to read"
    And my reading position in "Dracula" is still 40%

  @domain @approved
  Scenario: Reopening a finished book keeps it finished
    Given "Dracula" has status "finished"
    When I open "Dracula"
    Then "Dracula" has status "finished"
