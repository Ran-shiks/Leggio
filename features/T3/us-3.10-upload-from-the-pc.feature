@T3 @US-3.10
Feature: US-3.10 Upload books from the PC
  As the admin
  I want to drag books from the PC into the browser
  So that they land on my phone without cables

  Background:
    Given the server is running
    And a browser is connected as the admin
    And the shelf "Study" exists

  @web @approved
  Scenario: Drag and drop a book onto a shelf
    When I drag "calculus.pdf" onto the upload area and choose the shelf "Study"
    Then "calculus" appears in the library
    And the shelf "Study" contains "calculus"
    And the phone shows "calculus" in the library

  @server @approved
  Scenario: Uploaded books are marked as uploaded
    When I upload "calculus.pdf"
    Then the book source is "upload"
    And the filter "Uploaded from PC" shows "calculus"

  @server @approved
  Scenario: A duplicate upload is skipped
    Given the library contains a book imported from "dracula.epub"
    When I upload a file with exactly the same content
    Then the answer is "duplicate" with the id of the existing book
    And the browser shows "Already in your library: Dracula"

  @server @approved
  Scenario Outline: Uploads that are refused
    When I upload <file>
    Then the answer is "<answer>"

    Examples:
      | file                       | answer             |
      | a 301 MB PDF               | too large          |
      | "story.mobi"               | unsupported format |

  @server @approved
  Scenario: The size limit follows the settings
    Given the setting "server.max_upload_mb" is 500
    When I upload a 400 MB PDF
    Then the book is added to the library
