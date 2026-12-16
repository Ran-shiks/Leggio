@T2 @US-2.06
Feature: US-2.06 Export annotations as Markdown
  As the admin
  I want to export the annotations of a book
  So that I can use them in my study notes

  @domain @approved
  Scenario: The export follows a fixed Markdown layout
    Given "Dracula" by "Bram Stoker" has these annotations:
      | type      | colour | colour name | chapter   | position | quote                            | note             |
      | highlight | 2      | To quote    | Chapter 3 | 30%      | The castle is a veritable prison | Compare with ch1 |
      | bookmark  |        |             | Chapter 6 | 55%      |                                  |                  |
    When I export the annotations of "Dracula"
    Then the export is:
      """
      # Dracula
      Bram Stoker

      ## Chapter 3

      > The castle is a veritable prison

      To quote · 30%

      Note: Compare with ch1

      ## Chapter 6

      Bookmark · 55%
      """

  @domain @approved
  Scenario: PDF annotations show the page number
    Given "Thinking in Systems" has a highlight on page 12 with the quote "A system is more than the sum of its parts"
    When I export the annotations of "Thinking in Systems"
    Then the export contains "Page 12"

  @domain @approved
  Scenario: Deleted annotations are not exported
    Given "Dracula" has a deleted highlight "Listen to them"
    When I export the annotations of "Dracula"
    Then the export does not contain "Listen to them"

  @ui @approved
  Scenario: Share the export from the phone
    When I choose "Export annotations" for "Dracula"
    Then the Android share sheet opens with the file "Dracula - annotations.md"
