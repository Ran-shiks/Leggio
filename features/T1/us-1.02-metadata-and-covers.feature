@T1 @US-1.02
Feature: US-1.02 Read title, author and cover from the file
  As the admin
  I want Leggio to fill in title, author and cover by itself
  So that my library looks tidy without manual work

  @domain @approved
  Scenario: EPUB title and author come from the package metadata
    Given an EPUB file whose metadata has title "Dracula" and author "Bram Stoker"
    When I import it
    Then the book title is "Dracula"
    And the book author is "Bram Stoker"

  @domain @approved
  Scenario: Several authors are joined with a comma
    Given an EPUB file whose metadata has the authors "Terry Pratchett" and "Neil Gaiman"
    When I import it
    Then the book author is "Terry Pratchett, Neil Gaiman"

  @domain @approved
  Scenario: EPUB cover comes from the cover image declared in the package
    Given an EPUB file that declares a cover image
    When I import it
    Then the book has a cover made from that image

  @domain @approved
  Scenario: A book without a cover gets a placeholder
    Given an EPUB file that declares no cover image
    When I import it
    Then the book has no cover file
    And the library shows a placeholder cover with the book title

  @domain @approved
  Scenario: PDF title and author come from the document metadata
    Given a PDF file whose metadata has title "Thinking in Systems" and author "Donella Meadows"
    When I import it
    Then the book title is "Thinking in Systems"
    And the book author is "Donella Meadows"

  @domain @approved
  Scenario: Missing metadata falls back to the file name
    Given a PDF file named "my_thesis_final.pdf" with no title and no author in its metadata
    When I import it
    Then the book title is "my_thesis_final"
    And the book author is empty

  @domain @approved
  Scenario: PDF cover is the first page
    Given a PDF file with 12 pages
    When I import it
    Then the book has a cover rendered from page 1

  @domain @approved
  Scenario Outline: Leggio records whether a PDF contains text
    Given a PDF file "<file>" that <content>
    When I import it
    Then the book is marked as "<has text>"

    Examples:
      | file           | content                          | has text     |
      | article.pdf    | contains selectable text         | with text    |
      | scanned.pdf    | contains only scanned images     | without text |
